<?php
/**
 * Plugin Name: Lelaps Feedback
 * Description: Receives feedback from the Lelaps app and emails it to info@lelaps.gr. Stores no messages.
 * Version: 1.1.0
 * Requires PHP: 7.4
 * License: GPL-3.0-or-later
 *
 * Endpoint: POST https://<site>/wp-json/lelaps/v1/feedback
 * Body (JSON): {"message": "...", "email": "optional", "device": "optional", "diagnostics": "optional"}
 * "diagnostics" (1.1.0): the diagnostic report the user chose to add and saw before sending (app Phase 31).
 * Answers: 200 {"ok":true} | 400 bad input | 429 too many | 500 mail failed.
 *
 * Privacy (development-steps §2): the message and the report are only emailed, never saved in the database.
 * The only thing kept is a rate-limit counter for one hour, under a salted hash of the sender's IP address.
 */

if (!defined('ABSPATH')) {
    exit;
}

const LELAPS_FEEDBACK_TO = 'info@lelaps.gr';
const LELAPS_FEEDBACK_MIN = 3;
const LELAPS_FEEDBACK_MAX = 2000;
const LELAPS_FEEDBACK_PER_HOUR = 5;
const LELAPS_FEEDBACK_REPORT_MAX = 12000;

add_action('rest_api_init', function () {
    register_rest_route('lelaps/v1', '/feedback', [
        'methods' => 'POST',
        'callback' => 'lelaps_feedback_receive',
        'permission_callback' => '__return_true',
    ]);
});

function lelaps_feedback_receive(WP_REST_Request $request)
{
    $message = trim((string) $request->get_param('message'));
    $email = trim((string) $request->get_param('email'));
    $device = trim((string) $request->get_param('device'));
    $report = (string) $request->get_param('diagnostics');

    $length = mb_strlen($message);
    if ($length < LELAPS_FEEDBACK_MIN || $length > LELAPS_FEEDBACK_MAX) {
        return new WP_REST_Response(['ok' => false, 'error' => 'message'], 400);
    }
    // is_email() refuses line breaks, so the address cannot add mail headers.
    if ($email !== '' && !is_email($email)) {
        return new WP_REST_Response(['ok' => false, 'error' => 'email'], 400);
    }
    $device = mb_substr(preg_replace('/[\r\n]+/', ' ', $device), 0, 200);
    if (mb_strlen($report) > LELAPS_FEEDBACK_REPORT_MAX) {
        return new WP_REST_Response(['ok' => false, 'error' => 'diagnostics'], 400);
    }
    // Plain text in the mail body only: keep line breaks and tabs, drop other control characters.
    $report = trim(preg_replace('/[^\P{C}\n\t]+/u', '', str_replace("\r", '', $report)));

    $ip = isset($_SERVER['REMOTE_ADDR']) ? (string) $_SERVER['REMOTE_ADDR'] : '';
    $key = 'lelaps_fb_' . hash('sha256', wp_salt('nonce') . $ip);
    $count = (int) get_transient($key);
    if ($count >= LELAPS_FEEDBACK_PER_HOUR) {
        return new WP_REST_Response(['ok' => false, 'error' => 'rate'], 429);
    }
    set_transient($key, $count + 1, HOUR_IN_SECONDS);

    $body = "Message:\n" . $message . "\n\n"
        . 'Reply to: ' . ($email !== '' ? $email : '(not given)') . "\n"
        . 'Device: ' . ($device !== '' ? $device : '(not shared)') . "\n"
        . ($report !== '' ? "\nDiagnostic report (added by the user):\n" . $report . "\n" : '');
    $headers = ['Content-Type: text/plain; charset=UTF-8'];
    if ($email !== '') {
        $headers[] = 'Reply-To: ' . $email;
    }
    $sent = wp_mail(LELAPS_FEEDBACK_TO, 'Lelaps app feedback', $body, $headers);
    return new WP_REST_Response(['ok' => (bool) $sent], $sent ? 200 : 500);
}
