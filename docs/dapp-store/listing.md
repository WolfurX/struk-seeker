# dApp Store listing

The fields the Solana dApp Store publisher portal asks for, as they will be entered.

| Field | Value |
|---|---|
| App name (25 characters at most) | struk |
| Short description (50 characters at most) | Fact checker for crypto KOLs |
| Package name | `app.struk.seeker` |
| Website | https://struk-3ui.pages.dev |
| Terms of use | https://struk-3ui.pages.dev/terms |
| Privacy policy | https://struk-3ui.pages.dev/privacy |
| Icon, 512 by 512 | `icon-512.png` |
| Banner, 1200 by 600 | `banner-1200x600.png` |
| Screenshots, 1080 by 1920 | `screen-home-1080x1920.png`, `screen-result-1080x1920.png`, `screen-stamped-1080x1920.png`, `screen-wallet-1080x1920.png` |
| Release | the signed APK on the [release page](https://github.com/WolfurX/struk-seeker/releases/latest), `arm64-v8a` included |

## Long description

struk is a fact checker for crypto KOLs. Share a post about a Solana token from Telegram or X into struk, or paste it.

struk reads each figure the post states (market cap, liquidity, holders, top 10 share, volume, mint and freeze authority) and puts it beside what Coingecko's onchain data showed for the minute the post was made. Each claim gets a verdict: matches, off, or far off.

Stamp the result with your own wallet and its hash is written to Solana as a memo, so the result cannot be changed later without the change showing.

struk checks back after 1 hour, 24 hours and 7 days and notifies you with what the token did since the post.

The wallet screen shows whether the connected address holds a Seeker Genesis Token, and its SKR balance.

Data provided by CoinGecko.
