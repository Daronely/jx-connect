<?php
declare(strict_types=1);
ini_set('display_errors', '0');
header('Cache-Control: no-store');
function finishRequest(int $status) {
    http_response_code($status);
    exit;
}
if ($_SERVER['REQUEST_METHOD'] !== 'POST') finishRequest(405);
$home = dirname(__DIR__, 2);
$config = json_decode((string)file_get_contents($home . '/jx-alert-private.json'), true);
$key = $_SERVER['HTTP_X_JX_ALERT'] ?? '';
if (!$config || !preg_match('/^[a-f0-9]{40}$/D', $key) ||
    !hash_equals($config['hash'], hash('sha256', $key))) finishRequest(403);
if (!filter_var($config['recipient'], FILTER_VALIDATE_EMAIL)) finishRequest(503);
$lock = fopen($home . '/jx-alert-last', 'c+');
if (!$lock || !flock($lock, LOCK_EX)) finishRequest(503);
if (time() - intval(stream_get_contents($lock)) < 60) finishRequest(429);
$subject = '=?UTF-8?B?' . base64_encode('پیامک تازه داری') . '?=';
$time = (new DateTimeImmutable('now', new DateTimeZone('Asia/Tehran')))->format('H:i');
$time = strtr($time, array_combine(str_split('0123456789'), preg_split('//u', '۰۱۲۳۴۵۶۷۸۹', -1, PREG_SPLIT_NO_EMPTY)));
$html = str_replace('{{TIME}}', $time, file_get_contents(__DIR__ . '/mail.html'));
$text = "پیامک تازه داری. ساعت $time به وقت تهران\r\nhttps://jx3.ir/connect/";
$boundary = 'jx-' . bin2hex(random_bytes(16));
$headers = "From: JX Connect <no-reply@jx3.ir>\r\nMIME-Version: 1.0\r\nContent-Type: multipart/alternative; boundary=\"$boundary\"";
$body = '';
foreach (['plain' => $text, 'html' => $html] as $type => $content) {
    $body .= "--$boundary\r\nContent-Type: text/$type; charset=UTF-8\r\n";
    $body .= "Content-Transfer-Encoding: base64\r\n\r\n" . chunk_split(base64_encode($content));
}
$body .= "--$boundary--\r\n";
if (!mail($config['recipient'], $subject, $body, $headers, '-fno-reply@jx3.ir')) finishRequest(503);
rewind($lock);
ftruncate($lock, 0);
fwrite($lock, (string)time());
fclose($lock);
finishRequest(202);
