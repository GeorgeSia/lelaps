<?php
/**
 * Plugin Name: Lelaps Feedback
 * Description: Receives feedback from the Lelaps app and emails it to info@lelaps.gr. Stores no messages.
 * Version: 1.2.0
 * Requires PHP: 7.4
 * License: GPL-3.0-or-later
 *
 * Endpoint: POST https://<site>/wp-json/lelaps/v1/feedback
 * Body (JSON): {"message": "...", "email": "optional", "device": "optional", "diagnostics": "optional"}
 * "diagnostics" (1.1.0): the diagnostic report the user chose to add and saw before sending (app Phase 31).
 * Answers: 200 {"ok":true} | 400 bad input | 413 too big | 429 too many | 500 mail failed.
 * 1.1.1: only the JSON body is read; text fields must be valid UTF-8 text (no lists), control characters and
 * text-direction overrides removed from all fields, body size cap, a failed mail does not use up a send,
 * fixed one-hour windows for the limits, sender address found correctly behind the host's own proxy and for
 * IPv4 addresses written in IPv6 form.
 * 1.2.0: a limit is checked and counted in one database step, so parallel sends cannot get past it; the sender's own
 * limit comes before the limit for everyone, so one sender's extra tries never use up everyone's sends; forwarded
 * sender addresses count only from proxies listed in LELAPS_FEEDBACK_TRUSTED_PROXIES (none by default; when
 * X-Forwarded-For and X-Real-IP name different senders, both count), and an admin notice names a local proxy that
 * forwards addresses but is not listed.
 *
 * The host's own proxy (for example nginx in front of Apache): add its address, or several addresses and ranges, to
 * wp-config.php: define('LELAPS_FEEDBACK_TRUSTED_PROXIES', '127.0.0.1'); or '127.0.0.1, 10.0.0.0/8'.
 * Without it, every sender that comes through that proxy shares one limit.
 *
 * Privacy (development-steps §2): the message and the report are only emailed, never saved in the database.
 * The only things kept are rate-limit counters for the current clock hour: one under a salted hash of the sender's IP
 * address and the hour (IPv6: its /64 network), and one for all senders together. They are deleted at the first send
 * of a later hour, by a cleanup about 2 hours later, and when the plugin is turned off. For the admin notice, the
 * address of a local proxy that is not listed is kept (the proxy's own address, never a sender's).
 */

if (!defined('ABSPATH')) {
    exit;
}

const LELAPS_FEEDBACK_TO = 'info@lelaps.gr';
const LELAPS_FEEDBACK_MIN = 3;
const LELAPS_FEEDBACK_MAX = 2000;
const LELAPS_FEEDBACK_PER_HOUR = 5;
const LELAPS_FEEDBACK_ALL_PER_HOUR = 60;
const LELAPS_FEEDBACK_REPORT_MAX = 12000;
const LELAPS_FEEDBACK_BODY_MAX = 131072; // bytes; a full message and report with every character escaped fit
const LELAPS_FEEDBACK_EMAIL_MAX = 254;
const LELAPS_FEEDBACK_COUNTER = 'lelaps_fbc_'; // counter rows: lelaps_fbc_<YmdH>_<hash> and lelaps_fbc_<YmdH>_all
const LELAPS_FEEDBACK_PROXY_SEEN = 'lelaps_feedback_proxy_seen';
const LELAPS_FEEDBACK_CLEAN = 'lelaps_feedback_clean';

add_action('rest_api_init', function () {
    register_rest_route('lelaps/v1', '/feedback', [
        'methods' => 'POST',
        'callback' => 'lelaps_feedback_receive',
        'permission_callback' => '__return_true',
    ]);
});
add_action('admin_notices', 'lelaps_feedback_proxy_notice');
add_action(LELAPS_FEEDBACK_CLEAN, 'lelaps_feedback_forget_old');
register_deactivation_hook(__FILE__, 'lelaps_feedback_deactivate');

/**
 * The field from the JSON body as text, or null when it is not plain valid UTF-8 text (a list, an object, broken
 * bytes). Only the JSON body counts: never the address (?message=...), which would skip the size check and end up
 * in the server's access log.
 */
function lelaps_feedback_text(array $params, string $name)
{
    $value = $params[$name] ?? null;
    if ($value === null) {
        return '';
    }
    if (!is_string($value) && !is_int($value) && !is_float($value)) {
        return null;
    }
    $value = (string) $value;
    // preg_match with /u fails on broken UTF-8; works without the mbstring extension.
    return preg_match('//u', $value) === 1 ? $value : null;
}

/**
 * Removes control characters and text-direction overrides; keeps line breaks and tabs only when $lines is true.
 * Emoji joiners and new emoji stay (only \p{Cc} is removed, not all of \p{C}).
 */
function lelaps_feedback_clean(string $text, bool $lines): string
{
    $text = str_replace("\r", '', $text);
    $text = preg_replace('/[\x{202A}-\x{202E}\x{2066}-\x{2069}]+/u', '', $text);
    $text = $lines ? preg_replace('/[^\P{Cc}\n\t]+/u', '', (string) $text) : preg_replace('/\p{Cc}+/u', ' ', (string) $text);
    return trim((string) $text);
}

/** The address as bytes (4 for IPv4, 16 for IPv6; IPv4 written as IPv6 gives the 4 IPv4 bytes), or null. */
function lelaps_feedback_packed(string $ip): ?string
{
    if (filter_var($ip, FILTER_VALIDATE_IP) === false) {
        return null;
    }
    $packed = inet_pton($ip);
    if ($packed === false) {
        return null;
    }
    if (strlen($packed) === 16 && substr($packed, 0, 12) === str_repeat("\0", 10) . "\xff\xff") {
        return substr($packed, 12);
    }
    return $packed;
}

/** True for loopback, private and reserved addresses: a proxy there is probably the host's own. */
function lelaps_feedback_is_internal(string $ip): bool
{
    $packed = lelaps_feedback_packed($ip);
    // IPv4 written as IPv6 is checked as IPv4: PHP counts all of ::ffff:0:0/96 as reserved, public senders too.
    return $packed !== null
        && filter_var(inet_ntop($packed), FILTER_VALIDATE_IP, FILTER_FLAG_NO_PRIV_RANGE | FILTER_FLAG_NO_RES_RANGE) === false;
}

/**
 * True when $ip is a trusted proxy: an address or a range (10.0.0.0/8, fd00::/8) listed in the wp-config.php constant
 * LELAPS_FEEDBACK_TRUSTED_PROXIES, or else in the option lelaps_feedback_trusted_proxies. None by default: any sender
 * can write X-Forwarded-For, and a local address alone does not prove that the host's own proxy wrote it.
 */
function lelaps_feedback_trusted(string $ip): bool
{
    $packed = lelaps_feedback_packed($ip);
    $list = defined('LELAPS_FEEDBACK_TRUSTED_PROXIES')
        ? constant('LELAPS_FEEDBACK_TRUSTED_PROXIES')
        : get_option('lelaps_feedback_trusted_proxies', '');
    if ($packed === null || (!is_string($list) && !is_array($list))) {
        return false;
    }
    $entries = is_array($list) ? $list : preg_split('/[\s,]+/', $list, -1, PREG_SPLIT_NO_EMPTY);
    $size = strlen($packed) * 8;
    foreach ($entries as $entry) {
        if (!is_string($entry)) {
            continue;
        }
        $parts = explode('/', trim($entry), 2);
        $net = lelaps_feedback_packed($parts[0]);
        $bits = $parts[1] ?? (string) $size;
        if ($net === null || strlen($net) !== strlen($packed) || preg_match('/^\d{1,3}$/', $bits) !== 1 || (int) $bits > $size) {
            continue;
        }
        $bytes = intdiv((int) $bits, 8);
        $rest = (int) $bits % 8;
        if (substr($packed, 0, $bytes) === substr($net, 0, $bytes)
            && ($rest === 0 || ((ord($packed[$bytes]) ^ ord($net[$bytes])) & (0xff << (8 - $rest)) & 0xff) === 0)) {
            return true;
        }
    }
    return false;
}

/** Keeps the address of a local proxy that forwards sender addresses but is not trusted, for the admin notice. */
function lelaps_feedback_note_proxy(string $proxy): void
{
    if (get_option(LELAPS_FEEDBACK_PROXY_SEEN) !== $proxy) {
        update_option(LELAPS_FEEDBACK_PROXY_SEEN, $proxy, false);
    }
}

/** Tells admins how to trust a local proxy that forwards sender addresses, while all its senders share one limit. */
function lelaps_feedback_proxy_notice(): void
{
    $proxy = (string) get_option(LELAPS_FEEDBACK_PROXY_SEEN, '');
    if ($proxy === '' || !current_user_can('manage_options') || lelaps_feedback_trusted($proxy)) {
        return;
    }
    $text = sprintf(
        'Lelaps Feedback: feedback comes through a proxy at %1$s, so all senders share one limit (%2$d per hour). '
        . 'If %1$s is your host\'s own proxy, add this line to wp-config.php: '
        . 'define(\'LELAPS_FEEDBACK_TRUSTED_PROXIES\', \'%1$s\');',
        $proxy,
        LELAPS_FEEDBACK_PER_HOUR
    );
    echo '<div class="notice notice-warning"><p>' . esc_html($text) . '</p></div>';
}

/**
 * The sender's addresses for the rate limit, normally one: never stored, only hashed. X-Forwarded-For and X-Real-IP
 * count only when the request comes from a trusted proxy (see lelaps_feedback_trusted), never just because the
 * address is local. When the two headers name different senders, both count: a proxy that writes only one of them
 * passes the other on from the sender unchanged, and a made-up header must not take the real sender around the limit.
 */
function lelaps_feedback_senders(): array
{
    $remote = isset($_SERVER['REMOTE_ADDR']) ? trim((string) $_SERVER['REMOTE_ADDR']) : '';
    $forwarded = isset($_SERVER['HTTP_X_FORWARDED_FOR']) ? trim((string) $_SERVER['HTTP_X_FORWARDED_FOR']) : '';
    $real = isset($_SERVER['HTTP_X_REAL_IP']) ? trim((string) $_SERVER['HTTP_X_REAL_IP']) : '';
    $found = [];
    if (lelaps_feedback_trusted($remote)) {
        if ($forwarded !== '') {
            // Each proxy adds the address it got the request from at the END. Read from the right and stop at the
            // first address that is not a trusted proxy: that is the sender. Entries left of it are the sender's own
            // text. A broken entry stops the walk: then the last trusted proxy is counted, never a made-up address.
            $ip = $remote;
            foreach (array_reverse(explode(',', $forwarded)) as $hop) {
                $hop = trim($hop);
                if (lelaps_feedback_packed($hop) === null) {
                    break;
                }
                $ip = $hop;
                if (!lelaps_feedback_trusted($hop)) {
                    break;
                }
            }
            $found[] = $ip;
        }
        if (lelaps_feedback_packed($real) !== null && !lelaps_feedback_trusted($real)) {
            $found[] = $real;
        }
    } elseif (($forwarded !== '' || $real !== '') && lelaps_feedback_is_internal($remote)) {
        lelaps_feedback_note_proxy($remote);
    }
    if ($found === []) {
        $found[] = $remote;
    }
    return array_values(array_unique(array_map('lelaps_feedback_network', $found)));
}

/**
 * The address as counted. IPv4 written as IPv6 (::ffff:1.2.3.4) counts as that IPv4 address. IPv6 counts as its /64
 * network, so changing the last part of the address does not get around the limit.
 */
function lelaps_feedback_network(string $ip): string
{
    $packed = lelaps_feedback_packed($ip);
    if ($packed === null) {
        return $ip;
    }
    return strlen($packed) === 16 ? bin2hex(substr($packed, 0, 8)) : (string) inet_ntop($packed);
}

/**
 * The counters are plain rows in the options table, changed only by single SQL statements: 1.1.1 read a transient,
 * then wrote it, so parallel requests could all read the same count and all get past the limit. (Not transients: with
 * a persistent object cache they live outside the database, where these statements cannot reach them.)
 * Makes the counter row $name with the value 0 if it is not there yet; true when this call made it.
 */
function lelaps_feedback_row(string $name): bool
{
    global $wpdb;
    return $wpdb->query($wpdb->prepare(
        "INSERT IGNORE INTO {$wpdb->options} (option_name, option_value, autoload) VALUES (%s, '0', 'off')",
        $name
    )) === 1;
}

/** Takes one send from counter $name if it is below $limit: the check and the count are one guarded UPDATE. */
function lelaps_feedback_take(string $name, int $limit): bool
{
    global $wpdb;
    return $wpdb->query($wpdb->prepare(
        "UPDATE {$wpdb->options} SET option_value = option_value + 1 WHERE option_name = %s AND option_value < %d",
        $name,
        $limit
    )) === 1;
}

/** Gives one send back to each counter named. */
function lelaps_feedback_give_back(string ...$names): void
{
    global $wpdb;
    foreach ($names as $name) {
        $wpdb->query($wpdb->prepare(
            "UPDATE {$wpdb->options} SET option_value = option_value - 1 WHERE option_name = %s AND option_value > 0",
            $name
        ));
    }
}

/** Counter $name now (0 when there is no row). Only for a quick look before anything is written. */
function lelaps_feedback_count(string $name): int
{
    global $wpdb;
    return (int) $wpdb->get_var($wpdb->prepare("SELECT option_value FROM {$wpdb->options} WHERE option_name = %s", $name));
}

/** Deletes the counters of every hour except $hour (default: the current hour). Also the planned cleanup. */
function lelaps_feedback_forget_old($hour = ''): void
{
    global $wpdb;
    $hour = is_string($hour) && preg_match('/^\d{10}$/', $hour) === 1 ? $hour : gmdate('YmdH');
    $wpdb->query($wpdb->prepare(
        "DELETE FROM {$wpdb->options} WHERE option_name LIKE %s AND option_name NOT LIKE %s",
        $wpdb->esc_like(LELAPS_FEEDBACK_COUNTER) . '%',
        $wpdb->esc_like(LELAPS_FEEDBACK_COUNTER . $hour . '_') . '%'
    ));
}

/** Turning the plugin off deletes every counter, the proxy note and the planned cleanup. */
function lelaps_feedback_deactivate(): void
{
    global $wpdb;
    $wpdb->query($wpdb->prepare(
        "DELETE FROM {$wpdb->options} WHERE option_name LIKE %s",
        $wpdb->esc_like(LELAPS_FEEDBACK_COUNTER) . '%'
    ));
    delete_option(LELAPS_FEEDBACK_PROXY_SEEN);
    wp_clear_scheduled_hook(LELAPS_FEEDBACK_CLEAN);
}

function lelaps_feedback_too_many(): WP_REST_Response
{
    return new WP_REST_Response(['ok' => false, 'error' => 'rate'], 429);
}

function lelaps_feedback_receive(WP_REST_Request $request)
{
    if (strlen((string) $request->get_body()) > LELAPS_FEEDBACK_BODY_MAX) {
        return new WP_REST_Response(['ok' => false, 'error' => 'size'], 413);
    }
    $params = $request->get_json_params();
    $params = is_array($params) ? $params : [];
    $message = lelaps_feedback_text($params, 'message');
    $email = lelaps_feedback_text($params, 'email');
    $device = lelaps_feedback_text($params, 'device');
    $report = lelaps_feedback_text($params, 'diagnostics');
    if ($message === null || $email === null || $device === null || $report === null) {
        return new WP_REST_Response(['ok' => false, 'error' => 'input'], 400);
    }

    $message = lelaps_feedback_clean($message, true);
    $length = mb_strlen($message);
    if ($length < LELAPS_FEEDBACK_MIN || $length > LELAPS_FEEDBACK_MAX) {
        return new WP_REST_Response(['ok' => false, 'error' => 'message'], 400);
    }
    $email = trim($email);
    // is_email() refuses line breaks, commas and spaces, so the address cannot add mail headers or recipients.
    if ($email !== '' && (strlen($email) > LELAPS_FEEDBACK_EMAIL_MAX || !is_email($email))) {
        return new WP_REST_Response(['ok' => false, 'error' => 'email'], 400);
    }
    $device = mb_substr(lelaps_feedback_clean($device, false), 0, 200);
    if (mb_strlen($report) > LELAPS_FEEDBACK_REPORT_MAX) {
        return new WP_REST_Response(['ok' => false, 'error' => 'diagnostics'], 400);
    }
    // Plain text in the mail body only: keep line breaks and tabs, drop other control characters.
    $report = lelaps_feedback_clean($report, true);

    // Fixed one-hour windows (the clock hour in the name): a steady trickle of sends cannot keep a counter alive.
    $hour = gmdate('YmdH');
    $all = LELAPS_FEEDBACK_COUNTER . $hour . '_all';
    // Also a limit for everyone together, so the mailbox cannot be flooded from many addresses. Once it is used up,
    // answer at once: nothing is written, so a flood adds no rows.
    if (lelaps_feedback_count($all) >= LELAPS_FEEDBACK_ALL_PER_HOUR) {
        return lelaps_feedback_too_many();
    }
    // The sender's own limit first: a sender over it never uses up the sends of everyone else.
    $taken = [];
    foreach (lelaps_feedback_senders() as $sender) {
        $mine = LELAPS_FEEDBACK_COUNTER . $hour . '_' . hash('sha256', wp_salt('nonce') . $hour . $sender);
        lelaps_feedback_row($mine);
        if (!lelaps_feedback_take($mine, LELAPS_FEEDBACK_PER_HOUR)) {
            lelaps_feedback_give_back(...$taken);
            return lelaps_feedback_too_many();
        }
        $taken[] = $mine;
    }
    if (lelaps_feedback_row($all)) {
        // The first send of this hour: delete earlier hours, and plan a cleanup for when no one sends any more.
        lelaps_feedback_forget_old($hour);
        wp_schedule_single_event(time() + 2 * HOUR_IN_SECONDS, LELAPS_FEEDBACK_CLEAN);
    }
    if (!lelaps_feedback_take($all, LELAPS_FEEDBACK_ALL_PER_HOUR)) {
        // Others took the last sends after the quick look above: this one does not go, so give the sender's back.
        lelaps_feedback_give_back(...$taken);
        return lelaps_feedback_too_many();
    }

    $body = "Message:\n" . $message . "\n\n"
        . 'Reply to: ' . ($email !== '' ? $email : '(not given)') . "\n"
        . 'Device: ' . ($device !== '' ? $device : '(not shared)') . "\n"
        . ($report !== '' ? "\nDiagnostic report (added by the user):\n" . $report . "\n" : '');
    $headers = ['Content-Type: text/plain; charset=UTF-8'];
    if ($email !== '') {
        $headers[] = 'Reply-To: ' . $email;
    }
    $sent = wp_mail(LELAPS_FEEDBACK_TO, 'Lelaps app feedback', $body, $headers);
    if (!$sent) {
        // The mail did not go: give the attempt back, so a mail problem does not use up the user's sends.
        lelaps_feedback_give_back($all, ...$taken);
    }
    return new WP_REST_Response(['ok' => (bool) $sent], $sent ? 200 : 500);
}
