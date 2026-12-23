# struk for Seeker

**Closed on 2026-12-23.** The server behind the app was shut down after the hackathon: the released APK still installs, but it can no longer check a post.

A fact checker for crypto KOLs, on your phone. Share a post about a Solana token from Telegram or X into struk. It checks every figure the post states against Coingecko data for the minute it was posted, shows the result, lets you stamp that result on Solana with your own wallet, and notifies you after 1 hour, 24 hours and 7 days with what the token did.

"Struk" is Indonesian for a till receipt.

- Demo video (2:32): https://youtu.be/D_y4PkByG6U
- APK: https://github.com/WolfurX/struk-seeker/releases/latest
- Server and agent behind it: https://github.com/WolfurX/struk (live at https://struk-3ui.pages.dev)

Built for the Coingecko Long Tail hackathon, Seeker Mobile Apps track. Data by [Coingecko API](https://www.coingecko.com/en/api).

<p>
<img src="docs/screens/home.png" width="200" alt="Home: the check box and the list of your checks">
<img src="docs/screens/result.png" width="200" alt="Result: three claims beside what the data showed">
<img src="docs/screens/stamped.png" width="200" alt="The result stamped from the user's wallet, with the signature">
<img src="docs/screens/wallet.png" width="200" alt="Wallet: address, Seeker Genesis Token and SKR balance">
</p>

Screens from the signed release build on a phone (2026-12-09). The stamp in the third one is [`4Kpwear8…XnGJG`](https://explorer.solana.com/tx/4Kpwear8eLVgaxVwUNMcxtfPTSdXJCGBZQ4JKJNFc55mQ3Kt8mnzaVYSWddE1YF21pRCWEJnRnLDoCdFmhNXnGJG) on mainnet.

## Try it in two minutes

1. Install the APK from the [release page](https://github.com/WolfurX/struk-seeker/releases/latest) and open struk.
2. Tap "See an example" on the home screen. Or paste this link into the box and tap "Check post": `https://t.me/SolanaPumpAlerts/89938`. Or open any public Telegram channel that posts Solana token calls and share its newest post to struk.
3. The result shows each figure the post states beside what the data showed. A new post takes 5 to 20 seconds.
4. Tap "Stamp with my wallet", connect and confirm. The stamp is a mainnet memo, so the wallet needs about 0.0001 SOL.
5. The wallet screen shows the Seeker Genesis Token and SKR lines for the connected address.

With a newly posted call, tap "Notify me when struk checks back" and the first follow-up arrives an hour later.

## Why it is a phone app

The posts struk checks arrive on a phone, in Telegram channels and on X, and the decision to buy is made there, in the minute after reading. So the app sits where the post is:

- The Android share sheet sends a post straight into the check. No copy and paste.
- A launcher shortcut, "Check a post", opens the check from the home screen.
- Result links (`struk-3ui.pages.dev/r/...`) open in the app through verified App Links.
- The wallet on the phone signs the stamp. On a Seeker that is the Seed Vault.
- Follow-ups come as notifications, hours and days later, when nobody would think to look again.

## What it does

1. Check. Share or paste a Telegram post link or the text of any post. The result usually takes 5 to 20 seconds.
2. Result. Each claim in the post (market cap, liquidity, holders, top 10 share, volume, mint and freeze authority) beside what the data showed at the post's minute, with a verdict: matches, off, or far off. The Coingecko calls behind every figure are listed on the result.
3. Stamp. "Stamp with my wallet" writes the result's SHA-256 to Solana mainnet as a memo (`struk:v1:<hash>`), signed and sent from your own wallet. The result can then never be changed without the change showing. The wallet sets the network fee; Phantom charged 0.00008 SOL in our test.
4. Follow-ups. struk's server checks back after 1 hour, 24 hours and 7 days. The app notifies you each time with the token's market cap then and the change since the post.
5. Wallet. Shows the connected address, whether it holds a Seeker Genesis Token, and its SKR balance, read from Solana mainnet at a named slot.

## Install

Download the APK from the release page and open it. Android 8.0 or later. A wallet app that supports Mobile Wallet Adapter must be installed for the stamp (the Seeker's own wallet, Phantom, Solflare). Checking posts and reading results needs no wallet.

Connect, sign and the mainnet stamp were tested on Android 14 with Phantom, on the signed release build. The first stamp from it: [`3LSLegUa…NEAC9`](https://explorer.solana.com/tx/3LSLegUaAwKQ41FP8ivcffVRmfnpHEEbeTerdG2iBTXSBmFL85Uubx19CvfVYihVeByvTSqzPxeyPyHHcrvNEAC9) (2026-12-09). The stamp uses mainnet; Phantom charged 0.00008 SOL for it, so the wallet needs about 0.0001 SOL above its rent minimum.

## Build from source

Started from the official Solana Mobile template `mobile/kotlin-compose-minimal` ([solana-mobile/templates](https://github.com/solana-mobile/templates), commit 44efac7). Kotlin and Jetpack Compose, no WebView.

With Android Studio: open the folder and run the `app` configuration.

From a command line, with JDK 21, Gradle 9 and the Android SDK (platform 37):

```
cp .env.example .env        # fill in JAVA_HOME and ANDROID_HOME
set -a; . ./.env; set +a
gradle assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
gradle testDebugUnitTest
```

The app needs no API key and no server of your own: it calls struk's public server. To run the server yourself, follow the README in [WolfurX/struk](https://github.com/WolfurX/struk) and change `ORIGIN` in `app/src/main/java/app/struk/seeker/data/StrukApi.kt`.

## How Coingecko API is used

Every figure on a result comes from the Coingecko pro API's onchain endpoints for Solana. The app never calls Coingecko itself, so no key ships in the APK: it posts the text to struk's server (`POST /check`), which holds the key, calls Coingecko and returns the result with the list of calls it made. The app shows that list under "Coingecko API calls behind this result".

| Endpoint | What it feeds |
|---|---|
| `/onchain/networks/solana/tokens/{address}?include=top_pools` | Supply, reserve across the token's pools (the liquidity check), its top pool |
| `/onchain/networks/solana/tokens/{address}/ohlcv/minute?before_timestamp=` | Market cap at the post's minute, and every follow-up |
| `/onchain/networks/solana/tokens/{address}/ohlcv/hour?before_timestamp=` | 24 hour volume up to the post |
| `/onchain/networks/solana/tokens/{address}/info` | Holder count, mint and freeze authority |
| `/onchain/networks/solana/tokens/{address}/top_holders` | Top 10 share, with the pool's own account left out |
| `/onchain/search/pools?query={symbol}&network=solana` | Other tokens trading under the same symbol |

The minute candles are what make the app possible: a claim is checked against the minute it was made, even hours later, and the same call answers what happened next. Coingecko is credited on every result ("Data provided by CoinGecko").

## How Solana Mobile is used

- Seeker Connect 0.2.0 (`com.solanamobile:seeker-connect` and `seeker-connect-compose`) connects the wallet and carries the stamp: `signAndSendTransactions` with a memo transaction the app builds itself (`data/Solana.kt`, tested byte for byte against the server's own fingerprint message in `MemoStampTest`).
- Before every send the app looks through the wallet's recent transactions for an earlier stamp of the same result, so a retry cannot stamp twice.
- The app's identity (`https://struk-3ui.pages.dev`) is verified through Digital Asset Links, which wallets require before they sign.
- Seeker Genesis Token: the app repeats Solana Mobile's own check, a Token-2022 mint that is a member of the SGT group `GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te`.
- SKR: the balance of mint `SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3`.
- struk's server also writes its own fingerprint of every result to Solana mainnet, and reads the token's mint account from Solana to settle authority claims.

## Ready for the dApp Store

What the Solana dApp Store asks of a submission is in place. The submission itself has not been made: the publisher's identity check comes first.

- The release APK is signed with a release key of its own, not a debug key, and includes `arm64-v8a`. The package name is `app.struk.seeker`.
- The listing is in [`docs/dapp-store/`](docs/dapp-store/listing.md): name, descriptions, a 512 by 512 icon, a 1200 by 600 banner and four 1080 by 1920 screenshots.
- Website: https://struk-3ui.pages.dev. [Terms](https://struk-3ui.pages.dev/terms) and [privacy](https://struk-3ui.pages.dev/privacy) pages are public.

## What was built during the hackathon

All of it. The server and agent were started on 2026-12-03 and the app on 2026-12-06, from the template commit named above. The commit history of both repositories shows the dates.

## License

MIT, see `LICENSE`. The bundled JetBrains Mono fonts are under the SIL Open Font License (`licenses/`).
