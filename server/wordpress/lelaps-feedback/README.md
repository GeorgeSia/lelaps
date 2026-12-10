# Lelaps Feedback (WordPress plugin)

Receives the "Send feedback" messages from the app (development-steps Phase 25.4) and emails them to
info@lelaps.gr. No message is saved on the website. Only a one-hour rate-limit counter is kept, under a salted
hash of the sender's IP address (max 5 messages per hour per address).

## Install on lelaps.gr
1. Zip the folder: `lelaps-feedback/lelaps-feedback.php` → `lelaps-feedback.zip`.
2. WordPress admin → Plugins → Add New → Upload Plugin → choose the zip → Install → Activate.
3. Test from a computer (should answer `{"ok":true}` and an email should arrive at info@lelaps.gr):

   ```
   curl -X POST https://lelaps.gr/wp-json/lelaps/v1/feedback -H "Content-Type: application/json" -d "{\"message\":\"Test from curl\"}"
   ```

## If no email arrives
- WordPress sends mail with `wp_mail()`. Many hosts need an SMTP plugin (e.g. WP Mail SMTP) set up with the
  info@lelaps.gr mailbox, or mail lands in spam or is not sent.
- Wordfence may block or rate-limit REST calls: allow `POST /wp-json/lelaps/v1/feedback` if it answers 403.
