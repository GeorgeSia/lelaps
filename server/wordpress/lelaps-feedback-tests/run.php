<?php
// Test harness for the Lelaps Feedback plugin without WordPress (stand-ins for the WordPress functions it uses).
// Run: php -d display_errors=1 run.php ../lelaps-feedback/lelaps-feedback.php
define('ABSPATH', __DIR__); define('HOUR_IN_SECONDS', 3600);
$T = []; $MAILS = []; $ROUTES = [];
function add_action($h, $f) { $f(); }
function register_rest_route($ns, $r, $a) { global $ROUTES; $ROUTES[] = "$ns$r"; }
function get_transient($k) { global $T; return $T[$k] ?? false; }
function set_transient($k, $v, $e) { global $T; $T[$k] = $v; return true; }
function wp_salt($s) { return 'salt'; }
function is_email($e) { return (bool) preg_match('/^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$/', $e) ? $e : false; }
$MAILOK = true; function wp_mail($to, $sub, $body, $h) { global $MAILS, $MAILOK; $MAILS[] = compact('to','sub','body','h'); return $MAILOK; }
class WP_REST_Request { public $p; public $b; function __construct($p, $b = null) { $this->p = $p; $this->b = $b ?? json_encode($p); }
  function get_param($n) { return $this->p[$n] ?? null; } function get_json_params() { return $this->p; } function get_body() { return $this->b; } }
class WP_REST_Response { public $d; public $s; function __construct($d, $s) { $this->d = $d; $this->s = $s; } }
require $argv[1];
$fail = 0;
function check($name, $got, $want) { global $fail; $ok = $got === $want; if (!$ok) $fail++; printf("%s %-46s %s\n", $ok ? 'ok  ' : 'FAIL', $name, $ok ? '' : 'got ' . var_export($got, true)); }
function send($p, $ip = '203.0.113.5', $srv = [], $body = null) { global $T; $_SERVER = ['REMOTE_ADDR' => $ip] + $srv; return lelaps_feedback_receive(new WP_REST_Request($p, $body))->s; }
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
// behind the host's proxy
$T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '6.6.6.6, 192.0.2.10']);
check('proxy: last forwarded address counted', send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '7.7.7.7, 192.0.2.10']), 429);
check('proxy: other user not blocked', send(['message' => 'Rate'], '127.0.0.1', ['HTTP_X_FORWARDED_FOR' => '192.0.2.11']), 200);
check('proxy: X-Real-IP used if no XFF', (function () { global $T; $T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '10.0.0.2', ['HTTP_X_REAL_IP' => '192.0.2.20']); return send(['message' => 'Rate'], '10.0.0.2', ['HTTP_X_REAL_IP' => '192.0.2.21']); })(), 200);
$T = []; for ($i = 0; $i < 5; $i++) send(['message' => 'Rate'], '203.0.113.50', ['HTTP_X_FORWARDED_FOR' => '192.0.2.' . $i]);
check('direct: fake XFF ignored', send(['message' => 'Rate'], '203.0.113.50', ['HTTP_X_FORWARDED_FOR' => '192.0.2.99']), 429);
// everyone together: 60 per hour
$T = []; $ok = 0; for ($i = 1; $i <= 61; $i++) { if (send(['message' => 'All'], '192.0.2.' . $i) === 200) $ok++; }
check('global cap 60', $ok, 60);
check('keys use the clock hour', count(array_filter(array_keys($T), fn($k) => $k === 'lelaps_fb_all_' . gmdate('YmdH'))), 1);
check('no message text stored', strpos(serialize($T), 'All') , false);
check('emoji with joiner kept', (function () { global $T, $MAILS; $T = []; send(['message' => "Family 👨‍👩‍👧 ok"], '192.0.2.200'); return strpos(end($MAILS)['body'], "👨‍👩‍👧") !== false; })(), true);
check('direction override removed', (function () { global $T, $MAILS; $T = []; send(['message' => "abc\u{202E}fed"], '192.0.2.201'); return strpos(end($MAILS)['body'], "abcfed") !== false; })(), true);
check('only the JSON body is read', (function () { global $T; $T = []; $_SERVER = ['REMOTE_ADDR' => '192.0.2.202']; $r = new class([]) extends WP_REST_Request { function get_param($n) { return $n === 'message' ? 'From the address' : null; } }; return lelaps_feedback_receive($r)->s; })(), 400);
check('failed mail gives the send back', (function () { global $T, $MAILOK; $T = []; $MAILOK = false; $a = send(['message' => 'Mail down'], '192.0.2.203'); $MAILOK = true; return [$a, count(array_filter($T))]; })(), [500, 0]);
echo $fail ? "\n$fail FAILED\n" : "\nall passed\n";
