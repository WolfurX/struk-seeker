package app.struk.seeker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.struk.seeker.R
import app.struk.seeker.data.Entry
import app.struk.seeker.data.FOLLOW_AFTER_S
import app.struk.seeker.data.Finding
import app.struk.seeker.data.Format
import app.struk.seeker.data.Verdict
import app.struk.seeker.data.copiedNamesake
import app.struk.seeker.data.symbolShown
import app.struk.seeker.ui.theme.InnerShape
import app.struk.seeker.ui.theme.SlipType
import app.struk.seeker.ui.theme.StrukColors
import app.struk.seeker.ui.theme.strukColors

/** Where the follow-up notice action stands for a result. */
enum class Notify { Offer, On, Denied, Hidden }

/** The user's own stamp as the slip draws it. */
data class UserStamp(
    val address: String,
    /** The transaction on Solana; null only in the debug fixture state. */
    val signature: String?,
    /** 0 to 1 and a little past: the press. */
    val press: () -> Float = { 1f },
    /** 0 to 1: how much of the signature line is written. */
    val written: () -> Float = { 1f },
)

@Composable
@ReadOnlyComposable
fun verdictText(verdict: Verdict, flag: Boolean = false): String = stringResource(
    when (verdict) {
        Verdict.Matches -> R.string.verdict_matches
        Verdict.Off -> R.string.verdict_off
        Verdict.FarOff -> if (flag) R.string.verdict_no_match else R.string.verdict_far_off
        Verdict.Unverifiable -> R.string.verdict_unverifiable
    },
)

fun verdictColor(verdict: Verdict, c: StrukColors): Color = when (verdict) {
    Verdict.Matches -> c.ok
    Verdict.Off -> c.warn
    Verdict.FarOff -> c.bad
    Verdict.Unverifiable -> c.muted
}

@Composable
@ReadOnlyComposable
private fun span(s: Long): String = when {
    s < 120 -> stringResource(R.string.span_s, s.toInt())
    s < 3_600 -> stringResource(R.string.span_min, (s / 60).toInt())
    s < 172_800 -> stringResource(R.string.span_h, (s / 3_600).toInt())
    else -> stringResource(R.string.span_d, (s / 86_400).toInt())
}

/** "1 hour later", "24 hours later", "7 days later". */
@Composable
private fun later(s: Long): String = when {
    s < 3_600 -> pluralStringResource(R.plurals.since_later_minutes, (s / 60).toInt(), (s / 60).toInt())
    s < 172_800 -> pluralStringResource(R.plurals.since_later_hours, (s / 3_600).toInt(), (s / 3_600).toInt())
    else -> pluralStringResource(R.plurals.since_later_days, (s / 86_400).toInt(), (s / 86_400).toInt())
}

@Composable
@ReadOnlyComposable
private fun kindLabel(kind: String): String = stringResource(
    when (kind) {
        "market_cap" -> R.string.kind_market_cap
        "liquidity" -> R.string.kind_liquidity
        "volume_24h" -> R.string.kind_volume_24h
        "holders" -> R.string.kind_holders
        "top10_pct" -> R.string.kind_top10_pct
        "mint_revoked" -> R.string.kind_mint_revoked
        "freeze_revoked" -> R.string.kind_freeze_revoked
        else -> R.string.kind_other
    },
)

@Composable
@ReadOnlyComposable
private fun figure(kind: String, v: Double): String = when {
    kind == "holders" -> Format.grouped(v)
    kind == "top10_pct" -> Format.share(v)
    kind.endsWith("_revoked") && v > 0.0 -> stringResource(R.string.claim_flag_yes)
    kind == "mint_revoked" -> stringResource(R.string.claim_mint_still_set)
    kind == "freeze_revoked" -> stringResource(R.string.claim_freeze_still_set)
    else -> Format.money(v)
}

/** When the data is from, in the site's words (`site.rs`, `finding_text`). */
@Composable
@ReadOnlyComposable
private fun whenNote(f: Finding, atPost: Double?): String? {
    val low = f.low
    val high = f.high
    if (low == null || high == null) return null
    val lag = f.lagS
    return when {
        f.basis == "at_post" && f.kind == "market_cap" && lag != null && lag > 359 -> stringResource(R.string.note_last_trade, span(lag))
        f.basis == "at_post" && f.kind == "market_cap" ->
            if (low > 0.0 && high / low >= 2.0 && atPost != null) {
                stringResource(R.string.note_5min_swing, Format.swing(high / low), Format.money(atPost))
            } else {
                stringResource(R.string.note_5min)
            }
        f.basis == "at_post" -> stringResource(R.string.note_24h)
        lag != null && lag <= 900 -> stringResource(R.string.note_at_check, span(lag.coerceAtLeast(0)))
        lag != null -> stringResource(R.string.note_too_late, span(lag))
        else -> null
    }
}

/** One plain sentence on how the post's claims held up (the site's `verdict_sentence`). */
@Composable
fun verdictSentence(entry: Entry): String {
    val findings = entry.receipt.findings
    val live = findings.filter { it.kind !in entry.corrections }
    val matches = live.count { it.verdict == Verdict.Matches }
    val wrong = live.count { it.verdict == Verdict.Off || it.verdict == Verdict.FarOff }
    val unchecked = live.size - matches - wrong
    val withdrawn = findings.size - live.size
    return when {
        findings.isEmpty() -> stringResource(R.string.summary_none)
        findings.size == 1 && live.isEmpty() -> stringResource(R.string.summary_one_withdrawn)
        findings.size == 1 -> stringResource(
            R.string.summary_one,
            stringResource(
                when (live[0].verdict) {
                    Verdict.Matches -> R.string.summary_one_matches
                    Verdict.Off -> R.string.summary_one_off
                    Verdict.FarOff -> if (live[0].isFlag) R.string.summary_one_no_match else R.string.summary_one_far_off
                    Verdict.Unverifiable -> R.string.summary_one_unchecked
                },
            ),
        )
        matches == findings.size -> stringResource(R.string.summary_all, matches)
        else -> {
            val parts = buildList {
                if (matches > 0) add(pluralStringResource(R.plurals.summary_part_match, matches, matches))
                if (wrong > 0) add(pluralStringResource(if (matches == 0) R.plurals.summary_part_wrong_alone else R.plurals.summary_part_wrong, wrong, wrong))
                if (unchecked > 0) add(stringResource(R.string.summary_part_unchecked, unchecked))
                if (withdrawn > 0) add(stringResource(R.string.summary_part_withdrawn, withdrawn))
            }
            stringResource(R.string.summary_mixed, findings.size, parts.joinToString(", "))
        }
    }
}

/**
 * A result, laid out like a till slip and in the site's order: the verdict in one sentence, the
 * post, the claims with a stamp each, what the token did next, the fingerprint, and everything
 * technical folded under "Proof and technical details". Mono throughout; figures wrap, never cut.
 */
@Composable
fun ReceiptPaper(
    entry: Entry,
    modifier: Modifier = Modifier,
    stampProgress: (Int) -> Float = { 1f },
    userStamp: UserStamp? = null,
    notify: Notify = Notify.Hidden,
    onNotify: () -> Unit = {},
    onStopNotify: () -> Unit = {},
    onNotifySettings: () -> Unit = {},
    onOpen: (String) -> Unit = {},
    proofOpenAtStart: Boolean = false,
) {
    val c = strukColors
    val r = entry.receipt
    Column(
        modifier
            .paper(c.paper, c.line)
            .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp + ToothDepth),
    ) {
        // Masthead, as a shop prints its name at the head of a slip.
        Text(stringResource(R.string.app_name), style = SlipType.wordmark, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Rule()

        Text(verdictSentence(entry), style = SlipType.lead, color = c.ink, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(14.dp))
        SlipRow(stringResource(R.string.receipt_posted), Format.time(r.post.postedTs))
        SlipRow(stringResource(R.string.receipt_from)) {
            val author = r.post.author
            if (r.post.source == "pasted" || author.isEmpty()) {
                Value(stringResource(R.string.receipt_pasted))
            } else if (r.post.url.startsWith("https://")) {
                LinkValue(author, r.post.url, stringResource(R.string.receipt_open_post, author), onOpen = { onOpen(r.post.url) })
            } else {
                Value(author)
            }
        }
        // A token named after its own symbol is shown once.
        val named = r.token.name.takeUnless { it.equals(r.token.symbol, ignoreCase = true) }.orEmpty()
        SlipRow(stringResource(R.string.receipt_token), listOf(named, entry.symbolShown()).filter { it.isNotEmpty() }.joinToString(" "))
        SlipRow(stringResource(R.string.receipt_cap_then), r.atPostFdv?.let(Format::money) ?: stringResource(R.string.receipt_no_trade), muted = r.atPostFdv == null)

        Section(stringResource(R.string.section_claims))
        if (r.findings.isEmpty()) Text(stringResource(R.string.claims_none), style = SlipType.body, color = c.muted)
        r.findings.forEachIndexed { i, f ->
            if (i > 0) {
                Spacer(Modifier.height(10.dp))
                Hairline()
                Spacer(Modifier.height(10.dp))
            }
            Claim(f, r.atPostFdv, entry.corrections[f.kind], progress = { stampProgress(i) })
        }

        val copy = entry.copiedNamesake()
        if (copy?.fdvUsd != null) {
            Section(stringResource(R.string.section_copycat))
            Text(stringResource(R.string.copycat_line, entry.symbolShown(), Format.money(copy.fdvUsd)), style = SlipType.body, color = c.ink)
        }

        Section(stringResource(R.string.section_since))
        FOLLOW_AFTER_S.forEach { after ->
            val record = entry.followups.firstOrNull { it.afterS == after }
            val label = later(after)
            when {
                record != null && record.fdvUsd != null && record.changePct != null -> {
                    FollowRow(label, Format.money(record.fdvUsd), Format.pct(record.changePct), if (record.changePct > 0) c.ok else if (record.changePct < 0) c.bad else c.muted)
                    if (record.lastTradeTs != null && record.lastTradeTs <= r.post.postedTs) Note(stringResource(R.string.since_quiet), TextAlign.End)
                }
                record != null -> SlipRow(label, stringResource(R.string.since_no_price), muted = true)
                r.atPostFdv == null -> SlipRow(label, stringResource(R.string.since_no_price_at_post), muted = true)
                else -> SlipRow(label, stringResource(R.string.since_due, Format.dueTime(r.post.postedTs + after)), muted = true)
            }
        }
        when (notify) {
            Notify.Offer -> SlipLink(stringResource(R.string.since_notify), onNotify, Modifier.padding(top = 10.dp).offset(x = (-4).dp))
            Notify.On -> {
                Note(stringResource(R.string.since_notify_on), modifier = Modifier.padding(top = 8.dp))
                SlipLink(stringResource(R.string.since_notify_stop), onStopNotify, Modifier.padding(top = 10.dp).offset(x = (-4).dp))
            }
            Notify.Denied -> {
                Note(stringResource(R.string.since_notify_denied), modifier = Modifier.padding(top = 8.dp))
                SlipLink(stringResource(R.string.since_notify_settings), onNotifySettings, Modifier.padding(top = 10.dp).offset(x = (-4).dp))
            }
            Notify.Hidden -> Unit
        }

        // Fingerprint: struk's own on chain, and the user's stamp when they add it.
        Spacer(Modifier.height(16.dp))
        DashedRule()
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.section_fingerprint), style = SlipType.strong, color = c.ink, modifier = Modifier.weight(1f).semantics { heading() })
            if (userStamp != null) {
                Stamp(
                    stringResource(R.string.fingerprint_stamped_by_you),
                    c.accent,
                    progress = userStamp.press,
                    style = SlipType.stamp.copy(fontSize = SlipType.body.fontSize),
                    edge = 2.dp,
                    tilt = -4f,
                    from = 1.6f,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.fingerprint_by_struk), style = SlipType.body, color = c.ink)
        if (userStamp != null) {
            Spacer(Modifier.height(10.dp))
            Hairline()
            Spacer(Modifier.height(10.dp))
            SlipRow(stringResource(R.string.fingerprint_your_wallet), Format.middle(userStamp.address))
            val signature = userStamp.signature
            if (signature != null) {
                // The signature is written out as the stamp lands; it opens the transaction.
                val short = Format.middle(signature)
                SlipRow(stringResource(R.string.fingerprint_signature)) {
                    LinkValue(
                        short.take((short.length * userStamp.written()).toInt().coerceAtLeast(1)),
                        signature,
                        stringResource(R.string.fingerprint_open_explorer),
                        onOpen = { onOpen(explorerUrl(signature)) },
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        DashedRule()
        Proof(entry, onOpen, proofOpenAtStart)
        DashedRule()
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SlipLink(stringResource(R.string.attribution), { onOpen("https://www.coingecko.com") }, Modifier.padding(top = 14.dp, bottom = 6.dp))
        }
    }
}

@Composable
private fun Claim(f: Finding, atPost: Double?, withdrawn: String?, progress: () -> Float) {
    val c = strukColors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(kindLabel(f.kind), style = SlipType.body.copy(fontWeight = FontWeight.Medium), color = c.ink, modifier = Modifier.weight(1f))
        if (withdrawn != null) {
            Stamp(stringResource(R.string.verdict_withdrawn), c.warn, progress = progress)
        } else {
            Stamp(verdictText(f.verdict, f.isFlag), verdictColor(f.verdict, c), progress = progress)
        }
    }
    Spacer(Modifier.height(2.dp))
    Text("“${f.quote}”", style = SlipType.body, color = c.muted)
    Spacer(Modifier.height(6.dp))
    // A yes-or-no claim has no figure to repeat: the quote is what was said.
    if (f.claimed != null && !f.isFlag) SlipRow(stringResource(R.string.claim_said), figure(f.kind, f.claimed))
    val low = f.low
    val high = f.high
    val shows = when {
        low == null || high == null -> stringResource(R.string.claim_no_figure)
        figure(f.kind, low) == figure(f.kind, high) -> figure(f.kind, low)
        else -> stringResource(R.string.claim_range, figure(f.kind, low), figure(f.kind, high))
    }
    SlipRow(stringResource(R.string.claim_saw_coingecko), shows, muted = low == null || high == null)
    whenNote(f, atPost)?.let { Note(it, modifier = Modifier.padding(top = 2.dp)) }
    if (withdrawn != null) Text(stringResource(R.string.claim_withdrawn_reason, withdrawn), style = SlipType.body, color = c.ink, modifier = Modifier.padding(top = 4.dp))
}

/**
 * Everything technical, closed until asked for. It opens in place, at once: the motion table has
 * no row for it. Rows that can be tapped are kept 48 dp apart.
 */
@Composable
private fun Proof(entry: Entry, onOpen: (String) -> Unit, openAtStart: Boolean) {
    val c = strukColors
    val r = entry.receipt
    var open by rememberSaveable(entry.id) { mutableStateOf(openAtStart) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(InnerShape)
            .clickable(role = Role.Button, onClickLabel = stringResource(if (open) R.string.proof_hide else R.string.proof_show)) { open = !open }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.proof_title), style = SlipType.strong, color = c.ink, modifier = Modifier.weight(1f).semantics { heading() })
        Icon(StrukIcons.Chevron, null, Modifier.size(20.dp).rotate(if (open) 180f else 0f), tint = c.muted)
    }
    if (!open) return

    SlipRow(stringResource(R.string.proof_receipt), entry.id)
    SlipRow(stringResource(R.string.receipt_mint)) { CopyValue(r.token.mint, stringResource(R.string.copy_label_mint)) }
    SlipRow(stringResource(R.string.receipt_checked), Format.time(r.checkedTs))
    SlipRow(stringResource(R.string.proof_cap), stringResource(R.string.proof_cap_definition))

    r.solana?.let { s ->
        Sub(stringResource(R.string.section_solana))
        SlipRow(stringResource(R.string.solana_read_at), stringResource(R.string.solana_slot, Format.grouped(s.slot)))
        SlipRow(stringResource(R.string.solana_mint_authority)) { Authority(s.mintAuthority) }
        SlipRow(stringResource(R.string.solana_supply), s.supply?.let(Format::grouped).orEmpty())
        val indexed = r.token.supply
        if (s.supply != null && indexed != null && indexed > 0.0 && kotlin.math.abs(s.supply / indexed - 1.0) > 0.01) {
            Note(stringResource(R.string.solana_supply_note, Format.grouped(indexed)), TextAlign.End)
        }
        SlipRow(stringResource(R.string.solana_freeze_authority)) { Authority(s.freezeAuthority) }
        SlipRow(stringResource(R.string.solana_program), s.program)
    }

    if (r.sameSymbol.isNotEmpty()) {
        Sub(stringResource(R.string.proof_same_symbol))
        val lead = stringResource(R.string.proof_same_symbol_lead, r.sameSymbolCount, entry.symbolShown())
        Text(if (entry.copiedNamesake() == null) stringResource(R.string.proof_same_symbol_none) + " " + lead else lead, style = SlipType.body, color = c.ink)
        r.sameSymbol.forEach { n ->
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.proof_same_symbol_item, Format.money(n.fdvUsd ?: 0.0), n.firstPoolAt.take(10).ifEmpty { stringResource(R.string.proof_unknown) }),
                style = SlipType.body,
                color = c.ink,
            )
            // Each address sits under its own line of text, so neighbours stay a full target apart.
            Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp), contentAlignment = Alignment.CenterStart) {
                CopyValue(n.mint, stringResource(R.string.copy_label_mint))
            }
        }
    }

    val recorded = entry.followups.filter { it.fdvUsd != null && it.checkedTs > 0 }
    if (recorded.isNotEmpty()) {
        Sub(stringResource(R.string.proof_followups))
        recorded.forEach { SlipRow(later(it.afterS), stringResource(R.string.proof_followup_item, Format.time(it.checkedTs))) }
    }

    if (r.sources.isNotEmpty()) {
        Sub(stringResource(R.string.proof_sources))
        r.sources.forEachIndexed { i, source ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            Text(source.path, style = SlipType.note, color = c.ink)
            Note(stringResource(R.string.proof_source_answered, Format.time(source.fetchedTs)))
        }
    }

    Sub(stringResource(R.string.section_fingerprint))
    SlipRow(stringResource(R.string.fingerprint_sha)) { CopyValue(entry.hash, stringResource(R.string.copy_label_sha)) }
    val anchor = entry.anchor
    if (anchor == null) {
        SlipRow(stringResource(R.string.proof_solana), stringResource(R.string.fingerprint_queued), muted = true)
    } else {
        SlipRow(stringResource(R.string.proof_solana), clusterLabel(anchor.cluster))
        SlipRow(stringResource(R.string.fingerprint_signature)) {
            LinkValue(
                Format.middle(anchor.signature),
                anchor.signature,
                stringResource(R.string.fingerprint_open_explorer),
                onOpen = { onOpen("https://explorer.solana.com/tx/${anchor.signature}" + if (anchor.cluster == "mainnet-beta") "" else "?cluster=${anchor.cluster}") },
            )
        }
        SlipRow(stringResource(R.string.fingerprint_slot), Format.grouped(anchor.slot))
    }
    if (r.textSha256.isNotEmpty()) {
        SlipRow(stringResource(R.string.proof_post_text)) { CopyValue(r.textSha256, stringResource(R.string.copy_label_post_hash)) }
        Note(stringResource(R.string.proof_post_text_note))
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun Authority(address: String?) {
    if (address == null) Value(stringResource(R.string.solana_no_one)) else CopyValue(address, stringResource(R.string.copy_label_authority))
}

@Composable
@ReadOnlyComposable
private fun clusterLabel(cluster: String): String = when (cluster) {
    "mainnet-beta" -> stringResource(R.string.cluster_mainnet)
    "devnet" -> stringResource(R.string.cluster_devnet)
    else -> cluster
}

/**
 * An action printed on the slip: mono like the rest, in the accent. It takes one line of the slip
 * and its 48 dp target overflows evenly, so callers keep other targets 48 dp away.
 */
@Composable
private fun SlipLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        style = SlipType.body.copy(fontWeight = FontWeight.Medium),
        color = strukColors.accent,
        modifier = modifier
            .tallTarget()
            .clip(InnerShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp)
            .wrapContentHeight(),
    )
}

/** A dashed rule with the slip's block spacing around it. */
@Composable
private fun Rule() {
    Spacer(Modifier.height(14.dp))
    DashedRule()
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(16.dp))
    DashedRule()
    Spacer(Modifier.height(14.dp))
    Text(title, style = SlipType.strong, color = strukColors.ink, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(8.dp))
}

/** A heading inside the proof fold: quieter than a section, a hairline instead of a dashed rule. */
@Composable
private fun Sub(title: String) {
    Spacer(Modifier.height(12.dp))
    Hairline()
    Spacer(Modifier.height(12.dp))
    Text(title, style = SlipType.body.copy(fontWeight = FontWeight.Medium), color = strukColors.ink, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Value(text: String, muted: Boolean = false) {
    Text(text, style = SlipType.body, color = if (muted) strukColors.muted else strukColors.ink, textAlign = TextAlign.End)
}

@Composable
private fun Note(text: String, align: TextAlign = TextAlign.Start, modifier: Modifier = Modifier) {
    Text(text, style = SlipType.note, color = strukColors.muted, textAlign = align, modifier = modifier.fillMaxWidth())
}

/** Label left, value right, as a till prints a line. The value wraps under itself when it must. */
@Composable
fun SlipRow(label: String, modifier: Modifier = Modifier, value: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = SlipType.body, color = strukColors.muted)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.TopEnd) { value() }
    }
}

@Composable
fun SlipRow(label: String, value: String, muted: Boolean = false) = SlipRow(label) { Value(value, muted) }

/** A follow-up: when, the market cap then, the change. The change column is one width so the signs line up. */
@Composable
private fun FollowRow(label: String, value: String, change: String, changeColor: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = SlipType.body, color = strukColors.muted)
        Text(value, style = SlipType.body, color = strukColors.ink, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Text(change, style = SlipType.body, color = changeColor, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 64.dp).padding(start = 12.dp))
    }
}
