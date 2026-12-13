# Lelaps

Lelaps (Λαίλαψ) is the hound from Greek myth that always caught its prey.

Lelaps is an Android app that protects regular people from scams (calls, messages, links, risky apps) and protects their privacy (trackers, data leaks). All checks run on the phone. No account. Open source (GPL-3.0).

Status: in development (v1, Greece first).

- Product plan: [plan.md](plan.md)
- Development steps: [development-steps.md](development-steps.md)
- Developer setup: [docs/dev-env.md](docs/dev-env.md)

## Build

```bash
./gradlew assembleDebug
```

## Check

```bash
./gradlew ktlintCheck lintDebug test
```

## Support Lelaps

Lelaps is free, and every feature stays free. If you like the work, you can support it on [GitHub Sponsors](https://github.com/sponsors/GeorgeSia).

This branch (`github`) is the version shared outside Google Play: its Donate tab links to GitHub Sponsors instead of using Google Play payments.

## License

GPL-3.0-only. See [LICENSE](LICENSE).

Additional permission under GPL-3.0 section 7: you may link this program with the Google Play services, Google Play Billing and ML Kit libraries and distribute the result, as long as you follow the license of those libraries for those parts.
