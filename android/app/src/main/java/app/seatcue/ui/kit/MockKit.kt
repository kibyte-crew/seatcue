package app.seatcue.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.cardSurface
import kotlin.math.roundToInt
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens

// Mock spec section 0 geometry. Colours come from the active theme's tokens.
internal val SidePad = 21.dp
private val RowShape = RoundedCornerShape(18.dp)

private fun SeatCueTokens.accentLine(alpha: Float) = accent.copy(alpha = alpha)

/** Text readable on [bg]: the mock's soft `#cfe0da` on dark themes, the theme text on light ones, then pushed to 4.5:1. */
private fun SeatCueTokens.soft(bg: Color) = Contrast.ensure(if (isDark) Color(0xFFCFE0DA) else text, bg)

/** Chip text: selected = on-accent over every gradient stop, unselected = soft text over the screen background; always >= 4.5:1. */
internal fun chipTextColor(t: SeatCueTokens, selected: Boolean): Color =
    if (selected) t.primaryStops.fold(t.onPrimary) { c, stop -> Contrast.ensure(c, stop.compositeOver(t.bg)) } else t.soft(t.bg)

/** The height of every [MockChip]. */
internal val MockChipHeight = 39.dp

/** Pill chip: one line, fixed 39 dp height, ellipsis. An empty [text] (logo-only chip) keeps the same padding; [accessibleName] is what screen readers say; [trailing] sits after the text (a count). Selected = primary gradient with bold on-accent text. An [action] chip ("More dates", "+") does something instead of being an option: a button with no selected state. */
@Composable
fun MockChip(
    text: String, selected: Boolean, onClick: () -> Unit, leading: (@Composable RowScope.() -> Unit)? = null, modifier: Modifier = Modifier, accessibleName: String? = null,
    trailing: (@Composable () -> Unit)? = null, action: Boolean = false,
) {
    val t = LocalSeatCueTokens.current
    val color = chipTextColor(t, selected)
    Row(
        modifier.height(MockChipHeight).clip(CircleShape)
            .then(if (selected) Modifier.background(t.primaryBrush) else Modifier.border(1.5.dp, t.accentLine(0.2f), CircleShape))
            .clickable(role = if (action) Role.Button else Role.Checkbox, onClick = onClick)
            .semantics { if (!action) this.selected = selected; if (accessibleName != null) contentDescription = accessibleName }
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The content is its own Row so a leading mark and the text can share a baseline (`alignBy`) and still sit centred in the chip as a group.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Grey themes have no accent hue to tell a selected chip by, so it also carries a tick before everything else.
            // The tick is aligned by baseline too, centred on the text's capitals, so the text stays centred in the chip.
            val capPx = with(LocalDensity.current) { 14.5.sp.toPx() * CapHeightRatio }
            if (selected && !action && t.mono) Canvas(Modifier.size(14.dp).alignBy { ((it.measuredHeight + capPx) / 2).roundToInt() }.testTag("chip-tick")) {
                val w = 2.dp.toPx()
                val p = Path().apply { moveTo(size.width * 0.12f, size.height * 0.55f); lineTo(size.width * 0.40f, size.height * 0.82f); lineTo(size.width * 0.88f, size.height * 0.20f) }
                drawPath(p, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            leading?.invoke(this)
            if (text.isNotEmpty()) Text(
                text, Modifier.alignByBaseline().opticalCentred(14.5.sp), color = color, fontSize = 14.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            trailing?.invoke()
        }
    }
}

/** Read-only summary pills of the earlier choices; they wrap onto further lines (as the mock) instead of scrolling off the edge. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrumbStrip(items: List<String>) {
    if (items.isEmpty()) return
    val t = LocalSeatCueTokens.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 12.dp)) {
        // Each pill is one line, at most as wide as the row: a long theatre name is ellipsized instead of making extra rows.
        val cap = maxWidth
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.6.dp), verticalArrangement = Arrangement.spacedBy(7.6.dp)) {
            items.forEach {
                Box(Modifier.widthIn(max = cap).height(24.4.dp).background(t.accentLine(0.10f), CircleShape).padding(horizontal = 10.7.dp), contentAlignment = Alignment.Center) {
                    Text(it, color = Contrast.ensure(t.accent, t.accentLine(0.10f).compositeOver(t.bg)), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** UPPERCASE small label above a group. */
@Composable
fun SectionLabel(text: String) {
    val t = LocalSeatCueTokens.current
    Text(
        text.uppercase(), color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp,
        modifier = Modifier.padding(start = SidePad, end = SidePad, top = 3.dp, bottom = 9.dp),
    )
}

/** Search box with a drawn magnifier (no icon dependency). */
@Composable
fun SearchField(value: String, placeholder: String, onValueChange: (String) -> Unit, onFocusChange: (Boolean) -> Unit = {}, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val muted = Contrast.ensure(t.muted, t.bg)
    Row(
        // One fixed height (mock 49.6 dp) so the empty and the filled field are the same size and nothing below shifts while typing.
        modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 15.dp).height(49.6.dp)
            .background(t.text.copy(alpha = 0.05f), RoundedCornerShape(21.dp)).border(1.dp, t.hairline, RoundedCornerShape(21.dp))
            .padding(horizontal = 16.8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(18.dp)) {
            val w = 2.dp.toPx()
            drawCircle(muted, radius = size.width * 0.34f, center = Offset(size.width * 0.42f, size.height * 0.42f), style = Stroke(w))
            drawLine(muted, Offset(size.width * 0.68f, size.height * 0.68f), Offset(size.width * 0.92f, size.height * 0.92f), strokeWidth = w, cap = StrokeCap.Round)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value, onValueChange, singleLine = true, textStyle = TextStyle(color = t.text, fontSize = 16.sp), cursorBrush = SolidColor(t.accent),
                // The placeholder disappears once there is text, so the field is named by it explicitly (as Material's TextField does with its label).
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder }.onFocusChanged { onFocusChange(it.isFocused) },
            )
        }
    }
}

/** Surface for a group of rows: the shared card surface (glass in Frost), hairline border, 18 dp corners. */
@Composable
fun HairlineCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SidePad).cardSurface(RowShape), content = content)
}

/** Multi-select list row: checkbox, one-line title, optional one-line subtitle. [onSubtitleClick] makes the subtitle a link of its own (a retry), also offered to TalkBack as an action of the row. */
@Composable
fun CheckRow(
    title: String, subtitle: String?, checked: Boolean, onToggle: () -> Unit, leading: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, subtitleColor: Color? = null,
    subtitleTag: String? = null, onSubtitleClick: (() -> Unit)? = null,
) {
    val t = LocalSeatCueTokens.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = SidePad).padding(bottom = 9.dp)
            .cardSurface(RowShape, edge = t.accentLine(0.10f))
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .semantics {
                this.selected = checked
                if (onSubtitleClick != null) customActions = listOf(CustomAccessibilityAction("Retry checking formats") { onSubtitleClick(); true })
            }
            .padding(horizontal = 15.3.dp, vertical = 13.7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(7.6.dp))
                .then(if (checked) Modifier.background(t.accent) else Modifier.border(2.3.dp, t.accentLine(0.4f), RoundedCornerShape(7.6.dp))),
            contentAlignment = Alignment.Center,
        ) { if (checked) Text("✓", color = Contrast.ensure(t.onPrimary, t.accent), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, color = t.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = subtitleColor ?: Contrast.ensure(t.muted, t.bg), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.5.dp).then(if (subtitleTag != null) Modifier.testTag(subtitleTag) else Modifier).then(if (onSubtitleClick != null) Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onSubtitleClick).wrapContentHeight(Alignment.CenterVertically) else Modifier))
        }
    }
}

/**
 * Single-select option card: radio glyph, title, optional subtitle; selected = accent border and tint. [titleMaxLines] caps the title (ellipsis), for rows that must stay one line.
 * In a glass theme (Frost) the card is the shared glass surface, with the accent tint and border laid over it when selected.
 */
@Composable
fun RadioCard(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit, titleMaxLines: Int = Int.MAX_VALUE, badge: String? = null) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(21.dp)
    val paint = if (t.isGlass) {
        Modifier.cardSurface(shape).then(if (selected) Modifier.background(t.accentLine(0.07f)).border(1.dp, t.accent, shape) else Modifier)
    } else {
        Modifier.background(if (selected) t.accentLine(0.07f) else t.text.copy(alpha = 0.03f), shape)
            .border(1.dp, if (selected) t.accent else t.accentLine(0.14f), shape).clip(shape)
    }
    Row(
        Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 10.7.dp).then(paint)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected }
            .padding(15.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ringColor = if (selected) t.accent else Contrast.ensure(t.muted, t.bg)
        // Drawn, not the "◉"/"○" glyphs: the system font renders the dot of ◉ tiny. A ring, plus a dot inside it when selected.
        Canvas(Modifier.padding(top = 3.dp).size(18.dp).testTag(if (selected) "radio-on" else "radio-off")) {
            drawCircle(ringColor, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.8.dp.toPx()))
            if (selected) drawCircle(ringColor, radius = size.minDimension * 0.22f)
        }
        Column(Modifier.weight(1f)) {
            if (badge != null) Text(
                badge, Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(t.accent.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 2.dp),
                color = Contrast.ensure(t.accent, t.bg), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            )
            Text(title, color = t.text, fontSize = 16.sp, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp, modifier = Modifier.opticalPadding(top = 10.dp, bottom = 4.dp, fontSize = 13.sp))
        }
    }
}

/**
 * Label left, value right (bold). Tappable when [onClick] is set. Mock screen 8 row.
 * The value is measured first at its natural width (it wraps, end-aligned, only if it alone would take more than 45% of the row) and sits
 * flush with the row's right edge, the same x on every row; the label takes the rest and wraps.
 * With [onValueClick] the row is split in two touch targets, each at least 48 dp and not overlapping: the value ("Fix ›") acts, announced as
 * [valueAction]; the rest of the row ([onClick]) explains, announced as [bodyAction]. [tag] tags them `<tag>-fix` and `<tag>-why`, and the value text `<tag>-value`.
 */
@Composable
fun ValueRow(
    label: String, value: String, valueColor: Color? = null, onClick: (() -> Unit)?, modifier: Modifier = Modifier,
    onValueClick: (() -> Unit)? = null, valueAction: String? = null, bodyAction: String? = null, tag: String? = null,
    leadingIcon: ImageVector? = null, chevron: Boolean = false,
) {
    val t = LocalSeatCueTokens.current
    val split = onValueClick != null
    Layout(
        {
            Box(
                Modifier.heightIn(min = if (split) 48.dp else 0.dp)
                    .then(if (split && tag != null) Modifier.testTag("$tag-why") else Modifier)
                    .then(if (split && onClick != null) Modifier.clickable(onClickLabel = bodyAction, role = Role.Button, onClick = onClick) else Modifier)
                    .padding(vertical = if (split) 11.dp else 0.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, tint = t.text, modifier = Modifier.size(20.dp).testTag("row-icon"))
                    Text(label, Modifier.testTag("row-label").opticalCentred(15.3.sp), color = t.text, fontSize = 15.3.sp, lineHeight = 19.sp)
                }
            }
            Box(
                Modifier.heightIn(min = if (split) 48.dp else 0.dp).widthIn(min = if (split) 48.dp else 0.dp)
                    .then(if (split && tag != null) Modifier.testTag("$tag-fix") else Modifier)
                    .then(if (split) Modifier.clickable(onClickLabel = valueAction, role = Role.Button, onClick = onValueClick!!).padding(start = 15.3.dp) else Modifier),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        value, (if (tag != null) Modifier.testTag("$tag-value") else Modifier).weight(1f, fill = false).opticalCentred(15.3.sp),
                        color = Contrast.ensure(valueColor ?: t.accent, t.card.compositeOver(t.bg)), fontSize = 15.3.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End,
                    )
                    if (chevron) Icon(SymbolIcons.ChevronRight, contentDescription = null, tint = Contrast.ensure(t.muted, t.bg), modifier = Modifier.size(18.dp).testTag("row-chevron"))
                }
            }
        },
        modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 10.7.dp)
            .cardSurface(RowShape, edge = t.accentLine(0.10f))
            .then(if (onClick != null && !split) Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 15.3.dp, end = 15.3.dp, top = if (split) 0.dp else 17.5.dp, bottom = if (split) 0.dp else 17.5.dp),
    ) { ms, c ->
        val gap = 12.dp.roundToPx()
        val w = c.maxWidth
        val valueNat = ms[1].maxIntrinsicWidth(Int.MAX_VALUE)
        val value = ms[1].measure(Constraints(maxWidth = minOf(valueNat, (w * 0.45f).toInt())))
        val labelW = (w - value.width - gap).coerceAtLeast(0)
        val label = ms[0].measure(Constraints(minWidth = labelW, maxWidth = labelW))
        val h = maxOf(label.height, value.height, c.minHeight)
        layout(w, h) {
            label.placeRelative(0, (h - label.height) / 2)
            value.placeRelative(w - value.width, (h - value.height) / 2)
        }
    }
}

/** Full-width gradient pill, [height] tall (55 dp), with an optional leading [icon]. Disabled = dimmed over an opaque backing, so scrolled content never shows through it. */
@Composable
fun PrimaryCta(text: String, enabled: Boolean, onClick: () -> Unit, icon: ImageVector? = null, height: Dp = 55.dp) {
    val t = LocalSeatCueTokens.current
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(t.bg)) {
        Row(
            Modifier.fillMaxSize().alpha(if (enabled) 1f else 0.4f).background(t.primaryBrush)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = chipTextColor(t, true), modifier = Modifier.size(22.dp).testTag("cta-icon"))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, Modifier.opticalCentred(17.5.sp), color = chipTextColor(t, true), fontSize = 17.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

/** Outlined full-width pill, 55 dp tall. */
@Composable
fun SecondaryCta(text: String, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.fillMaxWidth().height(55.dp).clip(CircleShape).border(BorderStroke(1.5.dp, t.accentLine(0.3f)), CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, Modifier.opticalCentred(17.5.sp), color = Contrast.ensure(t.accent, t.bg), fontSize = 17.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/**
 * The shared wizard frame: back/close control and optional [topEnd] slot, 4-segment progress ([step] filled; null = no bar), title,
 * [subtitle] (the caller writes "Step N of 4"), crumbs, scrolling content and the pinned round [StepOrb] button with its step ring. A caller whose
 * pages slide passes [showCta] = false and draws one [StepCtaDock] above them, so the ring can animate between steps, and [bottomFade] = the dock's height
 * plus a ramp, so the scrolling content fades out over it. The bottom spacer stays either way.
 */
@Composable
fun StepScaffold(
    step: Int?, title: String, subtitle: String, backLabel: String, onBack: () -> Unit, crumbs: List<String>,
    ctaText: String = "", ctaEnabled: Boolean = false, onCta: () -> Unit = {}, ctaTag: String = "next", ctaHint: String? = null, ctaIcon: StepCtaIcon = StepCtaIcon.Arrow, ctaBusy: Boolean = false,
    showCta: Boolean = true, bottomFade: Dp = 0.dp, topEnd: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalSeatCueTokens.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 9.2.dp, end = SidePad, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    backLabel, color = Contrast.ensure(t.muted, t.bg), fontSize = 16.8.sp, maxLines = 1,
                    modifier = Modifier.testTag("back").clickable(role = Role.Button, onClick = onBack).padding(horizontal = 12.dp, vertical = 12.dp),
                )
                Spacer(Modifier.weight(1f))
                topEnd?.invoke()
            }
            if (step != null) Row(Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, top = 6.dp, bottom = 9.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    val on = i < step
                    Box(
                        Modifier.weight(1f).height(4.6.dp).testTag(if (on) "seg-on" else "seg-off").clip(RoundedCornerShape(3.dp))
                            .background(if (on) t.primaryBrush else SolidColor(t.accentLine(0.15f))),
                    )
                }
            }
            Text(
                title, color = t.text, fontFamily = t.titleFamily, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp,
                modifier = Modifier.testTag("step-title").padding(start = SidePad, end = SidePad, top = if (step == null) 21.dp else 6.dp),
            )
            Text(subtitle, color = Contrast.ensure(t.muted, t.bg), fontSize = 14.5.sp, modifier = Modifier.padding(start = SidePad, end = SidePad, top = 3.dp, bottom = 12.dp))
            val scroll = rememberScrollState()
            // The body's top 16 dp fades out (alpha mask, so no colour needs to match the glow) once it has scrolled; nothing is hard-cut under the header.
            BottomFadeBox(bottomFade, Modifier.weight(1f).fillMaxWidth(), enabled = bottomFade > 0.dp) {
                Column(Modifier.fillMaxSize().topFadeEdge(16.dp) { scroll.value > 0 }.verticalScroll(scroll)) {
                    CrumbStrip(crumbs)   // scrolls with the page, so it never pins over the first card
                    content()
                    Spacer(Modifier.height(56.dp + SidePad + SidePad).navigationBarsPadding())
                }
            }
        }
        if (showCta) StepCtaDock(if (step == null) 1f else step / 4f, ctaEnabled, ctaBusy, ctaIcon, ctaText, ctaTag, ctaHint, onCta, Modifier.align(Alignment.BottomCenter))
    }
}
