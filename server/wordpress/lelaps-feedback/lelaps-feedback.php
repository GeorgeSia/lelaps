<?php
/**
 * Plugin Name: Lelaps Feedback
 * Description: Receives feedback from the Lelaps app and emails it to info@lelaps.gr. Stores no messages.
 * Version: 1.1.1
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
 *
 * Privacy (development-steps §2): the message and the report are only emailed, never saved in the database.
 * The only things kept are rate-limit counters for the current clock hour (deleted after 2 hours): one under a salted
 * hash of the sender's IP address and the hour (IPv6: its /64 network), and one for all senders together.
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

add_action('rest_api_init', function () {
    register_rest_route('lelaps/v1', '/feedback', [
        'methods' => 'POST',
        'callback' => 'lelaps_feedback_receive',
        'permission_callback' => '__return_true',
    ]);
});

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

/** True for loopback and private addresses: then the request came through the host's own proxy. */
function lelaps_feedback_is_internal(string $ip): bool
{
    return filter_var($ip, FILTER_VALIDATE_IP) !== false
        && filter_var($ip, FILTER_VALIDATE_IP, FILTER_FLAG_NO_PRIV_RANGE | FILTER_FLAG_NO_RES_RANGE) === false;
}

/** The sender's address for the rate limit: never stored, only hashed. */
function lelaps_feedback_sender(): string
{
    $ip = isset($_SERVER['REMOTE_ADDR']) ? trim((string) $_SERVER['REMOTE_ADDR']) : '';
    // Behind the host's own proxy (nginx in front of Apache), REMOTE_ADDR is the proxy. The proxy adds the real
    // address as the LAST entry of X-Forwarded-For; earlier entries come from the sender and are not trusted.
    // Only used when REMOTE_ADDR is internal, so a sender cannot choose its address on a direct connection.
    if (lelaps_feedback_is_internal($ip)) {
        $forwarded = isset($_SERVER['HTTP_X_FORWARDED_FOR']) ? (string) $_SERVER['HTTP_X_FORWARDED_FOR'] : '';
        $parts = array_map('trim', explode(',', $forwarded));
        $last = end($parts);
        if (is_string($last) && filter_var($last, FILTER_VALIDATE_IP) !== false) {
            $ip = $last;
        } elseif (isset($_SERVER['HTTP_X_REAL_IP']) && filter_var($_SERVER['HTTP_X_REAL_IP'], FILTER_VALIDATE_IP) !== false) {
            $ip = (string) $_SERVER['HTTP_X_REAL_IP'];
        }
    }
    $packed = @inet_pton($ip);
    if ($packed !== false && strlen($packed) === 16) {
        // IPv4 written as IPv6 (::ffff:1.2.3.4): count it as that IPv4 address.
        if (substr($packed, 0, 12) === str_repeat("\0", 10) . "\xff\xff") {
            return inet_ntop(substr($packed, 12));
        }
        // IPv6: count the whole /64 network, so changing the last part of the address does not get around the limit.
        return bin2hex(substr($packed, 0, 8));
    }
    return $ip;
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

    // Fixed one-hour windows (the clock hour in the key): a steady trickle of sends cannot keep a counter alive.
    $hour = gmdate('YmdH');
    $key = 'lelaps_fb_' . hash('sha256', wp_salt('nonce') . $hour . lelaps_feedback_sender());
    $allKey = 'lelaps_fb_all_' . $hour;
    $count = (int) get_transient($key);
    // Also a limit for everyone together, so the mailbox cannot be flooded from many addresses.
    $all = (int) get_transient($allKey);
    if ($count >= LELAPS_FEEDBACK_PER_HOUR || $all >= LELAPS_FEEDBACK_ALL_PER_HOUR) {
        return new WP_REST_Response(['ok' => false, 'error' => 'rate'], 429);
    }
    set_transient($key, $count + 1, 2 * HOUR_IN_SECONDS);
    set_transient($allKey, $all + 1, 2 * HOUR_IN_SECONDS);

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
        set_transient($key, $count, 2 * HOUR_IN_SECONDS);
        set_transient($allKey, $all, 2 * HOUR_IN_SECONDS);
    }
    return new WP_REST_Response(['ok' => (bool) $sent], $sent ? 200 : 500);
}
