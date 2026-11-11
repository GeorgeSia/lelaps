"""Creates the donation products in Google Play: donate_eur_1 ... donate_eur_100 (one per whole euro).

The app lets people type any whole amount from 1 to 100 euros. Google Play needs one product per price,
so this makes 100 consumable one-time products. Nothing is unlocked by them.

Needs (user task, after the Play developer account exists, development-steps 15.4):
  1. Play Console > Setup > API access: link a Google Cloud project, create a service account,
     give it "Manage store presence" / financial permissions for the app.
  2. Download the service account JSON key (keep it outside git).
  3. pip install google-auth requests
  4. Upload at least one build that contains the billing library (closed test is enough).

Run:
  python tools/play-donation-products.py --key path/to/key.json --dry-run   (prints, sends nothing)
  python tools/play-donation-products.py --key path/to/key.json

Uses the Play Developer API v3 inappproducts endpoint. If Google retires it, create the products by hand
in Play Console > Monetize > In-app products with the same IDs and prices, or port this to
monetization.onetimeproducts.
"""
import argparse
import json
import sys

PACKAGE = "eu.lelaps.app"
API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{pkg}/inappproducts"
MIN, MAX = 1, 100


def product(amount: int) -> dict:
    return {
        "packageName": PACKAGE,
        "sku": f"donate_eur_{amount}",
        "status": "active",
        "purchaseType": "managedUser",
        "defaultPrice": {"priceMicros": str(amount * 1_000_000), "currency": "EUR"},
        "defaultLanguage": "en-US",
        "listings": {
            "en-US": {
                "title": f"Donation {amount} EUR",
                "description": "Thank you for supporting Lelaps. Nothing is unlocked: all features are free.",
            },
            "el-GR": {
                "title": f"Δωρεά {amount} EUR",
                "description": "Ευχαριστούμε που στηρίζετε το Lelaps. Δεν ξεκλειδώνει τίποτα: όλα είναι δωρεάν.",
            },
        },
    }


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    ap = argparse.ArgumentParser()
    ap.add_argument("--key", required=True, help="service account JSON key")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    products = [product(a) for a in range(MIN, MAX + 1)]
    if args.dry_run:
        print(json.dumps(products[:2], ensure_ascii=False, indent=2))
        print(f"... {len(products)} products in total (dry run, nothing sent)")
        return 0

    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2 import service_account

    creds = service_account.Credentials.from_service_account_file(
        args.key, scopes=["https://www.googleapis.com/auth/androidpublisher"]
    )
    session = AuthorizedSession(creds)
    url = API.format(pkg=PACKAGE)
    failed = 0
    for p in products:
        r = session.post(url, params={"autoConvertMissingPrices": "true"}, json=p, timeout=30)
        if r.status_code == 200:
            print("created", p["sku"])
        elif r.status_code == 409:
            print("exists ", p["sku"])
        else:
            failed += 1
            print("FAILED ", p["sku"], r.status_code, r.text[:300], file=sys.stderr)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
