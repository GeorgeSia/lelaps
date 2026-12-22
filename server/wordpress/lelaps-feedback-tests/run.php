<?php
// Test harness for the Lelaps Feedback plugin without WordPress (stand-ins for the WordPress functions it uses).
// Run: php -d display_errors=1 run.php ../lelaps-feedback/lelaps-feedback.php
// No set_transient / get_transient stand-ins on purpose: the counters must not be read, then written (1.2.0).
define('ABSPATH', __DIR__); define('HOUR_IN_SECONDS', 3600);
$T = []; $MAILS = []; $ROUTES = []; $HOOKS = []; $OPTIONS = []; $QUERIES = []; $CRON = []; $ADMIN = true; $STALE = false; $DEACTIVATE = null;
function add_action($h, $f) { global $HOOKS; $HOOKS[$h][] = $f; if ($h === 'rest_api_init') $f(); }
function do_action($h) { global $HOOKS; foreach ($HOOKS[$h] ?? [] as $f) $f(); }
function register_rest_route($ns, $r, $a) { global $ROUTES; $ROUTES[] = "$ns$r"; }
function get_option($k, $d = false) { global $OPTIONS; return $OPTIONS[$k] ?? $d; }
function update_option($k, $v, $a = null) { global $OPTIONS; $OPTIONS[$k] = $v; return true; }
function delete_option($k) { global $OPTIONS; unset($OPTIONS[$k]); return true; }
function register_deactivation_hook($file, $f) { global $DEACTIVATE; $DEACTIVATE = $f; }
function current_user_can($c) { global $ADMIN; return $ADMIN && $c === 'manage_options'; }
function esc_html($t) { return htmlspecialchars((string) $t, ENT_QUOTES); }
function wp_schedule_single_event($t, $h) { global $CRON; $CRON[$h] = $t; return true; }
function wp_clear_scheduled_hook($h) { global $CRON; unset($CRON[$h]); return 1; }
function wp_salt($s) { return 'salt'; }
function is_email($e) { return (bool) preg_match('/^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$/', $e) ? $e : false; }
$MAILOK = true; function wp_mail($to, $sub, $body, $h) { global $MAILS, $MAILOK; $MAILS[] = compact('to','sub','body','h'); return $MAILOK; }
// The options table: rows in $T (option_name => value). Each SQL statement acts on the rows at once, like the database.
class FakeWpdb {
  public $options = 'wp_options';
  function prepare($q, ...$a) { return [$q, $a]; }
  function esc_like($t) { return addcslashes($t, '_%\\'); }
  function query($p) { global $T, $QUERIES; [$q, $a] = $p; $QUERIES[] = $q;
    if ($q === "INSERT IGNORE INTO wp_options (option_name, option_value, autoload) VALUES (%s, '0', 'off')") { if (array_key_exists($a[0], $T)) return 0; $T[$a[0]] = 0; return 1; }
    if ($q === 'UPDATE wp_options SET option_value = option_value + 1 WHERE option_name = %s AND option_value < %d') { if (!array_key_exists($a[0], $T) || $T[$a[0]] >= $a[1]) return 0; $T[$a[0]]++; return 1; }
    if ($q === 'UPDATE wp_options SET option_value = option_value - 1 WHERE option_name = %s AND option_value > 0') { if (($T[$a[0]] ?? 0) <= 0) return 0; $T[$a[0]]--; return 1; }
    if ($q === 'DELETE FROM wp_options WHERE option_name LIKE %s AND option_name NOT LIKE %s' || $q === 'DELETE FROM wp_options WHERE option_name LIKE %s') {
      $like = fn($p) => stripslashes(substr($p, 0, -1)); // the patterns here are 'escaped prefix%'
      $n = 0; foreach (array_keys($T) as $k) { if (strpos($k, $like($a[0])) === 0 && (!isset($a[1]) || strpos($k, $like($a[1])) !== 0)) { unset($T[$k]); $n++; } } return $n; }
    throw new Exception("unexpected query: $q"); }
  function get_var($p) { global $T, $QUERIES, $STALE; [$q, $a] = $p; $QUERIES[] = $q;
    if ($q !== 'SELECT option_value FROM wp_options WHERE option_name = %s') throw new Exception("unexpected query: $q");
    // $STALE: another request takes the last send between this read and the update.
    if ($STALE) { $STALE = false; return '0'; }
    return array_key_exists($a[0], $T) ? (string) $T[$a[0]] : null; }
}
$wpdb = new FakeWpdb();
class WP_REST_Request { public $p; public $b; function __construct($p, $b = null) { $this->p = $p; $this->b = $b ?? json_encode($p); }
  function get_param($n) { return $this->p[$n] ?? null; } function get_json_params() { return $this->p; } function get_body() { return $this->b; } }
class WP_REST_Response { public $d; public $s; function __construct($d, $s) { $this->d = $d; $this->s = $s; } }
require $argv[1];
$fail = 0;
function check($name, $got, $want) { global $fail; $ok = $got === $want; if (!$ok) $fail++; printf("%s %-50s %s\n", $ok ? 'ok  ' : 'FAIL', $name, $ok ? '' : 'got ' . var_export($got, true)); }
function send($p, $ip = '203.0.113.5', $srv = [], $body = null) { global $T; $_SERVER = ['REMOTE_ADDR' => $ip] + $srv; return lelaps_feedback_receive(new WP_REST_Request($p, $body))->s; }
function allKey() { return 'lelaps_fbc_' . gmdate('YmdH') . '_all'; }
function notice() { ob_start(); do_action('admin_notices'); return ob_get_clean(); }
check('route registered', $ROUTES, ['lelaps/v1/feedback']);
check('normal with report', send(['message' => 'Hello test', 'email' => 'a@b.test', 'device' => 'Phone', 'diagnostics' => "line1\n\tline2"]), 200);
$m = end($MAILS); check('report in mail with tab', strpos($m['body'], "line1\n\tline2") !== false, true);
check('reply-to header', $m['h'][1], 'Reply-To: a@b.test');
check('no report part when empty', strpos(send(['message' => 'No report']) === 200 ? end($MAILS)['body'] : '', 'Diagnostic') , false);
check('message as list refused', send(['message' => ['a', 'b', 'c']]), 400);
check('report as object refused', send(['message' => 'Hello', 'diagnostics' => ['x' => 1]]), 400);
check('broken UTF-8 refused', send(['message' => "Hel\xC3\x28lo"], '203.0.113.6', [], '{}'), 400);
check('number as message ok', send(['message' => 12345], '203.0.113.7'), 200);
send(['message' => "Bell\x07 and esc\x1b[31m red\r\nnext", 'device' => "Pix\nel\x00 9", 'diagnostics' => "a\x07b\r\nc"], '203.0.113.8');
$b = end($MAILS)['body'];
check('control chars gone from message', strpos($b, "Bell and esc[31m red\nnext") !== false, true);
check('device one line, no NUL', strpos($b, "Device: Pix el  9\n") !== false || strpos($b, "Device: Pix el 9\n") !== false, true);
check('control chars gone from report', strpos($b, "ab\nc") !== false, true);
check('too short after cleaning', send(['message' => "\x07\x07a "], '203.0.113.9'), 400);
check('report 12000 ok', send(['message' => 'Big', 'diagnostics' => str_repeat('x', 12000)], '203.0.113.10'), 200);
check('report 12001 refused', send(['message' => 'Big', 'diagnostics' => str_repeat('x', 12001)], '203.0.113.11'), 400);
check('body over 128 KB refused', send(['message' => 'Big'], '203.0.113.12', [], str_repeat('x', 131073)), 413);
$greek = str_repeat('α', 2000); $rep = str_repeat('·', 12000);
$esc = json_encode(['message' => $greek, 'diagnostics' => $rep]);
check('max sizes, all escaped, fit body cap', strlen($esc) <= 131072, true);
check('email header trick refused', send(['message' => 'Hello', 'email' => "a@b.test\nBcc: c@d.test"], '203.0.113.13'), 400);
check('two recipients refused', send(['message' => 'Hello', 'email' => 'a@b.test,c@d.test'], '203.0.113.14'), 400);
check('email over 254 refused', send(['message' => 'Hello', 'email' => str_repeat('a', 250) . '@b.test'], '203.0.113.15'), 400);
// per-sender limit: 5 per clock hour
$T = []; $r = []; for ($i = 0; $i < 6; $i++) $r[] = send(['message' => 'Rate'], '198.51.100.1');
check('6th from one sender blocked', $r, [200, 200, 200, 200, 200, 429]);
check('other sender still ok', send(['message' => 'Rate'], '198.51.100.2'), 200);
$T = []; $r = []; for ($i = 0; $i < 6; $i++) $r[] = send(['message' => 'Rate'], '::ffff:198.51.100.3');
check('IPv4-in-IPv6 counted alone', $r[5], 429);
check('another IPv4-in-IPv6 not blocked', send(['message' => 'Rate'], '::ffff:198.51.100.4'), 200);
check('same IPv4 plain = same counter', send(['message' => 'Rate'], '198.51.100.3'), 429);
$T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '2001:db8:1:2::' . dechex($i + 1));
check('IPv6 same /64 blocked', send(['message' => 'Rate'], '2001:db8:1:2::ff'), 429);
check('IPv6 other /64 ok', send(['message' => 'Rate'], '2001:db8:1:3::1'), 200);
// 1.2.0: counted in one guarded update each, the sender's own limit before the limit for everyone
$T = []; $QUERIES = []; for ($i = 0; $i < 20; $i++) send(['message' => 'Rate'], '198.51.100.9');
check('sender over its limit uses no shared sends', $T[allKey()], 5);
check('counting is one guarded update', count(array_filter($QUERIES, fn($q) => strpos($q, 'option_value + 1 WHERE option_name = %s AND option_value < %d') !== false)) > 0, true);
$T = []; for ($i = 1; $i <= 60; $i++) send(['message' => 'All'], '192.0.2.' . $i);
$STALE = true; $r = send(['message' => 'Race'], '198.51.100.20');
$mine = array_filter($T, fn($v, $k) => $k !== allKey() && $v === 0, ARRAY_FILTER_USE_BOTH);
check('shared limit reached in between: send given back', [$r, $T[allKey()], count($mine)], [429, 60, 1]);
// behind the host's proxy: forwarded addresses count only from proxies set as trusted (1.2.0)
$OPTIONS = ['lelaps_feedback_trusted_proxies' => '127.0.0.1, 10.0.0.0/8, fd00::/8'];
$T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '6.6.6.6, 192.0.2.10']);
check('proxy: last forwarded address counted', send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '7.7.7.7, 192.0.2.10']), 429);
check('proxy: other user not blocked', send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.11']), 200);
check('proxy: X-Real-IP used if no XFF', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '10.0.0.2', ['HTTP_X_REAL_IP' => '192.0.2.20']); return send(['message' => 'Rate'], '10.0.0.2', ['HTTP_X_REAL_IP' => '192.0.2.21']); })(), 200);
check('proxy: chain of trusted proxies read from the right', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => "6.6.6.$i, 192.0.2.30, 10.0.0.9"]); return send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.30, 10.0.0.8']); })(), 429);
check('proxy: IPv4 in IPv6 form matches', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '::ffff:127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.40']); return [send(['message' => 'Rate'], '::ffff:127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.40']), send(['message' => 'Rate'], '::ffff:127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.41'])]; })(), [429, 200]);
check('proxy: IPv6 range', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], 'fd00::5', ['HTTP_X_FORWARDED_FOR' => '192.0.2.50']); return [send(['message' => 'Rate'], 'fd00::5', ['HTTP_X_FORWARDED_FOR' => '192.0.2.50']), send(['message' => 'Rate'], 'fd00::5', ['HTTP_X_FORWARDED_FOR' => '192.0.2.51'])]; })(), [429, 200]);
check('proxy: both headers counted when they differ', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => "6.6.6.$i", 'HTTP_X_REAL_IP' => '192.0.2.70']); return [send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '6.6.6.99', 'HTTP_X_REAL_IP' => '192.0.2.70']), send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_REAL_IP' => '192.0.2.71'])]; })(), [429, 200]);
check('proxy: same sender in both headers counted once', (function () { global $T; $T = []; send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.72', 'HTTP_X_REAL_IP' => '192.0.2.72']); return count($T); })(), 2);
check('proxy: X-Real-IP of a trusted proxy is no sender', (function () { global $T; $T = []; send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.73, 10.0.0.9', 'HTTP_X_REAL_IP' => '10.0.0.9']); return count($T); })(), 2);
check('proxy: broken last entry counts as the proxy', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => "192.0.2.6$i, unknown"]); return send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.69, unknown']); })(), 429);
$T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '203.0.113.50', ['HTTP_X_FORWARDED_FOR' => '192.0.2.' . $i]);
check('direct: fake XFF ignored', send(['message' => 'Rate'], '203.0.113.50', ['HTTP_X_FORWARDED_FOR' => '192.0.2.99']), 429);
check('no notice while the proxy is trusted', notice(), '');
// not set as trusted (the default): a local address alone is not enough
$OPTIONS = [];
$T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.' . $i]);
check('untrusted local proxy: XFF ignored', send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.99']), 429);
check('untrusted local proxy: X-Real-IP ignored', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '10.0.0.2', ['HTTP_X_REAL_IP' => "192.0.2.2$i"]); return send(['message' => 'Rate'], '10.0.0.2', ['HTTP_X_REAL_IP' => '192.0.2.29']); })(), 429);
$n = notice();
check('admin told how to trust the proxy', strpos($n, 'LELAPS_FEEDBACK_TRUSTED_PROXIES') !== false && strpos($n, '10.0.0.2') !== false, true);
check('notice only for admins', (function () { global $ADMIN; $ADMIN = false; $n = notice(); $ADMIN = true; return $n; })(), '');
check('notice gone once trusted', (function () { global $OPTIONS; $OPTIONS['lelaps_feedback_trusted_proxies'] = '10.0.0.2'; $n = notice(); unset($OPTIONS['lelaps_feedback_trusted_proxies']); return $n; })(), '');
check('no note for a direct sender', (function () { global $OPTIONS, $T; $OPTIONS = []; $T = []; send(['message' => 'Direct'], '203.0.113.60', ['HTTP_X_FORWARDED_FOR' => '192.0.2.1']); return notice(); })(), '');
// everyone together: 60 per hour
$T = []; $ok = 0; for ($i = 1; $i <= 61; $i++) { if (send(['message' => 'GlobalCapText'], '192.0.2.' . $i) === 200) $ok++; }
check('global cap 60', $ok, 60);
check('a full hour adds no sender rows', (function () { global $T; $before = count($T); for ($i = 1; $i <= 50; $i++) send(['message' => 'Late'], '198.18.0.' . $i); return count($T) - $before; })(), 0);
check('keys use the clock hour', array_key_exists(allKey(), $T), true);
check('no message text stored', strpos(serialize($T), 'GlobalCapText') , false);
// counters are deleted: at the first send of a new hour, and by a planned cleanup 2 hours later
check('earlier hours deleted at a new hour', (function () { global $T; $T = ['lelaps_fbc_2000010100_all' => 9, 'lelaps_fbc_2000010100_abc' => 3, 'other_option' => 1]; send(['message' => 'New hour'], '192.0.2.210'); return [array_key_exists('lelaps_fbc_2000010100_all', $T), array_key_exists('lelaps_fbc_2000010100_abc', $T), array_key_exists('other_option', $T), $T[allKey()]]; })(), [false, false, true, 1]);
check('cleanup planned about 2 hours later', abs(($CRON['lelaps_feedback_clean'] ?? 0) - (time() + 2 * HOUR_IN_SECONDS)) < 60, true);
check('planned cleanup keeps this hour', (function () { global $T; $T['lelaps_fbc_2000010100_old'] = 1; do_action('lelaps_feedback_clean'); return [array_key_exists('lelaps_fbc_2000010100_old', $T), array_key_exists(allKey(), $T)]; })(), [false, true]);
check('emoji with joiner kept', (function () { global $T, $MAILS; $T = []; send(['message' => "Family \u{1F468}\u{200D}\u{1F469}\u{200D}\u{1F467} ok"], '192.0.2.200'); return strpos(end($MAILS)['body'], "\u{1F468}\u{200D}\u{1F469}\u{200D}\u{1F467}") !== false; })(), true);
check('direction override removed', (function () { global $T, $MAILS; $T = []; send(['message' => "abc\u{202E}fed"], '192.0.2.201'); return strpos(end($MAILS)['body'], "abcfed") !== false; })(), true);
check('only the JSON body is read', (function () { global $T; $T = []; $_SERVER = ['REMOTE_ADDR' => '192.0.2.202']; $r = new class([]) extends WP_REST_Request { function get_param($n) { return $n === 'message' ? 'From the address' : null; } }; return lelaps_feedback_receive($r)->s; })(), 400);
check('failed mail gives the send back', (function () { global $T, $MAILOK; $T = []; $MAILOK = false; $a = send(['message' => 'Mail down'], '192.0.2.203'); $MAILOK = true; return [$a, count(array_filter($T))]; })(), [500, 0]);
$OPTIONS = ['lelaps_feedback_trusted_proxies' => "10.1.2.0/23\n2001:db8::/32 bad 1.2.3.4/33 ::1,,192.0.2.0/"];
check('trusted ranges', array_map('lelaps_feedback_trusted', ['10.1.3.255', '10.1.4.0', '10.1.1.255', '2001:db8:ffff::1', '2001:db9::1', '1.2.3.4', '::1', '::2', '::ffff:10.1.2.9', '192.0.2.1', 'nonsense', '']), [true, false, false, true, false, false, true, false, true, false, false, false]);
check('turning off deletes counters, the note and the cleanup', (function () { global $T, $OPTIONS, $CRON, $DEACTIVATE; $T = ['lelaps_fbc_2000010100_all' => 1, allKey() => 2, 'other_option' => 1]; $OPTIONS['lelaps_feedback_proxy_seen'] = '10.0.0.2'; $CRON['lelaps_feedback_clean'] = 1; ($DEACTIVATE)(); return [array_keys($T), isset($OPTIONS['lelaps_feedback_proxy_seen']), isset($CRON['lelaps_feedback_clean'])]; })(), [['other_option'], false, false]);
// last: a constant cannot be taken back
define('LELAPS_FEEDBACK_TRUSTED_PROXIES', '192.168.1.1');
check('wp-config constant wins over the option', [lelaps_feedback_trusted('192.168.1.1'), lelaps_feedback_trusted('10.1.2.3')], [true, false]);
echo $fail ? "\n$fail FAILED\n" : "\nall passed\n";
