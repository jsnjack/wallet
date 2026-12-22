package io.github.jsnjack.wallet.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jsnjack.wallet.R
import io.github.jsnjack.wallet.core.Card
import io.github.jsnjack.wallet.core.CardDate
import io.github.jsnjack.wallet.core.CardDates
import io.github.jsnjack.wallet.core.CardKind
import io.github.jsnjack.wallet.core.CardList
import io.github.jsnjack.wallet.core.CardLooks
import io.github.jsnjack.wallet.core.CardOrder
import io.github.jsnjack.wallet.core.CardText
import io.github.jsnjack.wallet.core.FlightCheck
import io.github.jsnjack.wallet.core.FlightRef
import io.github.jsnjack.wallet.core.LiveFlight
import io.github.jsnjack.wallet.core.Nearness
import io.github.jsnjack.wallet.core.UpNext
import io.github.jsnjack.wallet.core.UpNextReason
import io.github.jsnjack.wallet.flight.FlightText
import io.github.jsnjack.wallet.platform.Biometrics
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.FormatStyle
import kotlin.math.abs

private val TILE_GAP = 8.dp

private data class GridSection(val key: String, val cards: List<Card>, val heading: (@Composable () -> Unit)?)

/**
 * The card grid keeps "Up next" just above the bottom bar. Pending parcels
 * make the grid fill from the top so every parcel row pushes All cards down.
 * "Coming up", one heading per day, does the same in most-used order, which otherwise opens at the
 * bottom with that section out of sight.
 */
@Composable
fun GridScreen(vm: WalletViewModel) {
    val all by vm.cards.collectAsStateWithLifecycle()
    val visible by vm.visible.collectAsStateWithLifecycle()
    val comingUp by vm.comingUp.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val archivedMatches by vm.archivedMatches.collectAsStateWithLifecycle()
    val upNext by vm.upNext.collectAsStateWithLifecycle()
    val favourites by vm.favourites.collectAsStateWithLifecycle()
    val parcels by vm.parcels.collectAsStateWithLifecycle()
    val groupSizes by vm.groupSizes.collectAsStateWithLifecycle()
    val flightChecks by vm.flightChecks.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val order by vm.order.collectAsStateWithLifecycle()
    val showParcelSection by vm.showParcelSection.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<Card?>(null) }
    var confirmDelete by remember { mutableStateOf<Card?>(null) }
    var more by remember { mutableStateOf(false) }
    val ltr = LocalLayoutDirection.current
    val showRail = favourites.isNotEmpty() && query.isBlank()
    val showNowBar = upNext.isNotEmpty() && query.isBlank()
    val shownParcels = remember(parcels, query) { parcels.filter { CardList.matches(it, query) } }
    val mostUsed = order == CardOrder.MOST_USED
    // Not tied to the search text, so the layout stays put while typing.
    val fromTop = parcels.isNotEmpty() || (mostUsed && comingUp.isNotEmpty())
    val bottomUp = mostUsed && !fromTop
    val bottomSpace = 76.dp + (if (showRail) RAIL_HEIGHT + 10.dp else 0.dp) + (if (showNowBar) NOW_BAR_HEIGHT else 0.dp)

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // The grid must end above the keyboard so search results stay visible.
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            TitleBar(
                title = stringResource(R.string.app_name),
                subtitle = pluralStringResource(R.plurals.card_count, all.size + parcels.size, all.size + parcels.size),
            )
            when {
                all.isEmpty() && parcels.isEmpty() && archivedMatches.isEmpty() ->
                    Hint(stringResource(R.string.grid_empty_title), stringResource(R.string.grid_empty_body))
                query.isNotBlank() && visible.isEmpty() && shownParcels.isEmpty() && archivedMatches.isEmpty() ->
                    Hint(stringResource(R.string.grid_no_match), null)
                else -> CompositionLocalProvider(LocalLayoutDirection provides if (mostUsed) LayoutDirection.Rtl else ltr) {
                    // Enter the grid at its new starting edge when the first or last parcel or dated card changes the layout.
                    val gridState = key(fromTop) { rememberLazyGridState() }
                    val days = remember(comingUp, query.isBlank(), now) { if (query.isBlank()) CardDates.byDay(comingUp, now) else emptyList() }
                    // Each day takes its heading and its cards.
                    val datedItems = days.sumOf { it.cards.size + 1 }
                    LaunchedEffect(showParcelSection, shownParcels.isNotEmpty(), datedItems, gridState) {
                        if (showParcelSection && shownParcels.isNotEmpty()) {
                            gridState.scrollToItem(datedItems)
                            vm.parcelSectionShown()
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        reverseLayout = bottomUp,
                        contentPadding = PaddingValues(start = SCREEN_PADDING, end = SCREEN_PADDING, top = 8.dp, bottom = bottomSpace),
                        horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                        verticalArrangement = Arrangement.spacedBy(TILE_GAP, if (fromTop) Alignment.Top else Alignment.Bottom),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val allTitle: @Composable () -> Unit = { SectionTitle(stringResource(R.string.grid_all_cards)) }
                        val sections = (
                            days.map { day -> GridSection("day-${day.date}", day.cards) { DayTitle(day.date, now.toLocalDate()) } } +
                                GridSection("parcels", shownParcels) { SectionTitle(stringResource(R.string.grid_parcel_drop_off)) } +
                                GridSection("all", visible, allTitle.takeIf { days.isNotEmpty() || shownParcels.isNotEmpty() })
                            ).filter { it.cards.isNotEmpty() }
                        // Reverse the emission order with reverseLayout so headings stay above their tiles.
                        for (section in if (bottomUp) sections.asReversed() else sections) {
                            val heading = {
                                section.heading?.let { title ->
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "${section.key}-title") {
                                        CompositionLocalProvider(LocalLayoutDirection provides ltr) { title() }
                                    }
                                }
                            }
                            if (!bottomUp) heading()
                            items(section.cards, key = { it.id }) { card ->
                                CompositionLocalProvider(LocalLayoutDirection provides ltr) {
                                    GridTile(card, groupSizes[card.id] ?: 1, now, vm, onMenu = { menuFor = card })
                                }
                            }
                            if (bottomUp) heading()
                        }
                        if (archivedMatches.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "archive-matches") {
                                CompositionLocalProvider(LocalLayoutDirection provides ltr) { ArchivedMatches(archivedMatches, vm) }
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter)) {
            // Up next stays put above the rail, in reach and visible however far the grid scrolls.
            if (showNowBar) {
                Box(Modifier.padding(start = SCREEN_PADDING, end = SCREEN_PADDING, bottom = NOW_BAR_GAP)) {
                    NowBar(upNext, flightChecks, onOpen = vm::openCard)
                }
            }
            if (showRail) FavouritesRail(favourites, onOpen = vm::openCard, onMenu = { menuFor = it }, onArrange = vm::arrangeFavourites)
            BottomBar(
                query = query,
                onQuery = { vm.query.value = it },
                onOpenFirst = { (shownParcels.firstOrNull() ?: visible.firstOrNull() ?: archivedMatches.firstOrNull())?.let { vm.openCard(it.id) } },
                onMore = { more = true },
                onAdd = vm::startScan,
                modifier = Modifier,
            )
        }
    }

    // The pickers live here, not in the sheet: the sheet closes as a picker opens and would take the result with it.
    val pickers = rememberImportPickers(vm)
    if (more) MoreSheet(vm, pickers, onDismiss = { more = false })
    menuFor?.let { card -> CardMenuSheet(card, vm, onDelete = { confirmDelete = card }, onDismiss = { menuFor = null }) }
    confirmDelete?.let { card ->
        val count = groupSizes[card.id] ?: 1
        ConfirmSheet(
            title = stringResource(R.string.delete_title, card.name),
            body = if (count > 1) pluralStringResource(R.plurals.delete_group_body, count, count) else stringResource(R.string.delete_body),
            confirm = stringResource(R.string.action_delete),
            onConfirm = { vm.deleteTile(card.id); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
}

private val RAIL_HEIGHT = 82.dp
private val NOW_BAR_GAP = 8.dp

// The capsule (a 40 dp badge with 6 dp around it) plus the gap below it.
private val NOW_BAR_HEIGHT = 52.dp + NOW_BAR_GAP

/**
 * Favourites in a fixed strip just above the bottom bar: always one tap
 * away, even when the grid above is scrolled. Fills from the right and
 * scrolls sideways past four. Long-press and drag a tile sideways to move
 * it; long-press and let go for its menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavouritesRail(cards: List<Card>, onOpen: (String) -> Unit, onMenu: (Card) -> Unit, onArrange: (List<String>) -> Unit) {
    // The order shown while a tile is dragged; saved when the finger lifts.
    var order by remember(cards) { mutableStateOf(cards) }
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val step = with(LocalDensity.current) { (RAIL_TILE_WIDTH + RAIL_GAP).toPx() }
    val haptics = LocalHapticFeedback.current
    val moveRight = stringResource(R.string.rail_move_right)
    val moveLeft = stringResource(R.string.rail_move_left)
    val arrange = { from: Int, to: Int -> onArrange(CardList.moved(order.map { it.id }, from, to)) }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = SCREEN_PADDING).height(RAIL_HEIGHT - 8.dp),
    ) {
        // Right to left like the grid: the first favourite sits by the right thumb, so a higher index is further left.
        LazyRow(
            reverseLayout = true,
            contentPadding = PaddingValues(7.dp),
            horizontalArrangement = Arrangement.spacedBy(RAIL_GAP, Alignment.End),
        ) {
            items(order, key = { it.id }) { card ->
                val lifted = card.id == dragged
                MiniTile(
                    card.name,
                    card.color,
                    flight = card.kind == CardKind.BOARDING_PASS,
                    modifier = Modifier
                        .then(
                            if (lifted) {
                                Modifier.zIndex(1f).graphicsLayer {
                                    translationX = offset
                                    scaleX = LIFTED_SCALE
                                    scaleY = LIFTED_SCALE
                                }
                            } else {
                                Modifier.animateItem()
                            },
                        )
                        .width(RAIL_TILE_WIDTH)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        // Tap, long-press and drag in one handler: a separate click handler took the touch first,
                        // so the drag never started. A tap opens the card; holding lifts the tile, which then
                        // follows the finger; letting go without moving opens the menu.
                        .pointerInput(card.id) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var tapped = false
                                var cancelled = false
                                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    // Null when the strip scrolled sideways instead, which consumes the move.
                                    val up = waitForUpOrCancellation()
                                    if (up != null) {
                                        up.consume()
                                        tapped = true
                                    } else {
                                        cancelled = true
                                    }
                                }
                                if (tapped) {
                                    onOpen(card.id)
                                    return@awaitEachGesture
                                }
                                if (cancelled) return@awaitEachGesture
                                dragged = card.id
                                offset = 0f
                                var moved = false
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val ended = drag(down.id) { change ->
                                    offset += change.positionChange().x
                                    change.consume()
                                    if (abs(offset) > viewConfiguration.touchSlop) moved = true
                                    val index = order.indexOfFirst { it.id == card.id }
                                    // Half a tile past a neighbour swaps the two; the offset keeps the tile under the finger.
                                    val target = when {
                                        offset < -step / 2 && index < order.lastIndex -> index + 1
                                        offset > step / 2 && index > 0 -> index - 1
                                        else -> index
                                    }
                                    if (target != index) {
                                        order = order.toMutableList().apply { add(target, removeAt(index)) }
                                        offset += if (target > index) step else -step
                                    }
                                }
                                when {
                                    !ended -> order = cards
                                    moved -> onArrange(order.map { it.id })
                                    else -> onMenu(card)
                                }
                                dragged = null
                                offset = 0f
                            }
                        }
                        .semantics {
                            val index = order.indexOfFirst { it.id == card.id }
                            role = Role.Button
                            onClick { onOpen(card.id); true }
                            onLongClick { onMenu(card); true }
                            customActions = listOfNotNull(
                                CustomAccessibilityAction(moveRight) { arrange(index, index - 1); true }.takeIf { index > 0 },
                                CustomAccessibilityAction(moveLeft) { arrange(index, index + 1); true }.takeIf { index < order.lastIndex },
                            )
                        },
                )
            }
        }
    }
}

private val RAIL_GAP = 6.dp
private const val LIFTED_SCALE = 1.08f

private val RAIL_TILE_WIDTH = 86.dp

@Composable
private fun ArchivedMatches(cards: List<Card>, vm: WalletViewModel) {
    Column {
        Text(
            stringResource(R.string.archive_title),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        )
        Group {
            cards.forEachIndexed { i, card ->
                if (i > 0) GroupDivider()
                CardRow(card, stringResource(kindLabel(card.kind))) { vm.openCard(card.id) }
            }
        }
    }
}

@Composable
private fun Hint(title: String, body: String?) {
    Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 120.dp), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
    }
}

/**
 * "Up next" as a dark capsule, like One UI's Now Bar on the lock screen.
 * Swipe sideways when several cards are due. A flight with live information
 * shows its status, gate and expected departure.
 */
@Composable
private fun NowBar(items: List<UpNext>, flightChecks: Map<String, FlightCheck>, onOpen: (String) -> Unit) {
    val pager = rememberPagerState { items.size }
    val accent = colorResource(R.color.now_bar_accent)
    HorizontalPager(state = pager, pageSpacing = 8.dp, modifier = Modifier.fillMaxWidth()) { page ->
        val item = items[page]
        val card = item.card
        val live = FlightRef.of(card)?.takeIf { item.reason == UpNextReason.FLIGHT }?.let { flightChecks[it.id]?.flight }
        Surface(onClick = { onOpen(card.id) }, shape = CircleShape, color = colorResource(R.color.now_bar), contentColor = Color.White) {
            Row(Modifier.padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    if (card.kind == CardKind.BOARDING_PASS) {
                        Icon(painterResource(R.drawable.ic_flight), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                    } else {
                        Text(CardLooks.monogram(card.name), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text((live?.let { liveLabel(it) } ?: upNextLabel(item)).uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = accent, maxLines = 1)
                    Text(
                        card.flight?.let { "${it.code} · ${it.from} → ${it.to}" } ?: card.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val time = live?.departure?.toLocalTime() ?: when (item.reason) {
                    UpNextReason.EXPIRES_SOON -> card.expires
                    UpNextReason.STARTS_TODAY -> card.validFrom
                    else -> card.event
                }?.time
                val trailing = time?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                    ?: if (items.size > 1) "${page + 1}/${items.size}" else null
                if (trailing != null) Text(trailing, color = accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

// "Boarding · Gate D7"; null when the service gave neither, so the plain label shows.
@Composable
private fun liveLabel(live: LiveFlight): String? = listOfNotNull(
    FlightText.state(live.state)?.let { stringResource(it) },
    live.departureGate?.let { stringResource(R.string.flight_gate_value, it) },
).joinToString(" · ").ifEmpty { null }

@Composable
private fun upNextLabel(item: UpNext): String = when (item.reason) {
    UpNextReason.FLIGHT -> item.card.event?.let { stringResource(R.string.up_next_departs, dayTimeText(it)) }
        ?: stringResource(R.string.up_next_flight)
    UpNextReason.EVENT_TODAY -> item.card.event?.let { stringResource(R.string.up_next_event_at, dayTimeText(it)) }
        ?: stringResource(R.string.up_next_event)
    UpNextReason.STARTS_TODAY -> item.card.validFrom?.let { stringResource(R.string.up_next_valid_from, dayTimeText(it, inSentence = true)) }
        ?: stringResource(R.string.up_next_valid)
    UpNextReason.EXPIRES_SOON -> item.card.expires?.let { stringResource(R.string.up_next_expires_at, dayTimeText(it)) }
        ?: stringResource(R.string.up_next_expires)
}

/** A small brand-coloured square with the card's monogram, or a plane for flights. */
@Composable
fun Monogram(card: Card, modifier: Modifier = Modifier) {
    val content = Color(CardLooks.contentColor(card.color))
    Box(modifier.clip(RoundedCornerShape(11.dp)).background(Color(card.color)), contentAlignment = Alignment.Center) {
        if (card.kind == CardKind.BOARDING_PASS) {
            Icon(painterResource(R.drawable.ic_flight), contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        } else {
            Text(CardLooks.monogram(card.name), color = content, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** A one-line card entry inside a [Group], used for archived cards. */
@Composable
fun CardRow(card: Card, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Monogram(card, Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(card.flight?.let { "${it.code} · ${it.from} → ${it.to}" } ?: card.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** The day above its "Coming up" cards: "Today · Tue 22 Dec", "Friday 25 December", or "Other tickets" without a date. */
@Composable
private fun DayTitle(date: LocalDate?, today: LocalDate) {
    val locale = LocalConfiguration.current.locales[0]
    fun format(skeleton: String) = date?.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)).orEmpty()
    val text = when (date?.let { CardDates.nearness(it, today) }) {
        null -> stringResource(R.string.grid_other_tickets)
        Nearness.TODAY -> stringResource(R.string.grid_day_near, stringResource(R.string.day_today), format("EEEdMMM"))
        Nearness.TOMORROW -> stringResource(R.string.grid_day_near, stringResource(R.string.day_tomorrow), format("EEEdMMM"))
        Nearness.WEEKDAY, Nearness.DATE -> format("EEEEdMMMM")
        Nearness.DATE_WITH_YEAR -> format("EEEEdMMMMyyyy")
    }
    Text(
        text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
    )
}

/** A heading inside the grid, such as "Parcels" or "All cards". */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun GridTile(card: Card, count: Int, now: LocalDateTime, vm: WalletViewModel, onMenu: () -> Unit) {
    val parcel = card.kind.parcel
    val needsDate = CardDates.needsDate(card)
    // The form shows the number, so a locked card needs the same check as its code.
    val afterUnlock = rememberUnlock(card, vm)
    CardTile(
        name = card.name,
        count = count,
        date = if (parcel) null else CardDates.next(card, now),
        label = when {
            parcel -> parcelLabel(card)
            needsDate -> stringResource(R.string.tile_add_date)
            else -> null
        },
        onLabel = if (needsDate) ({ afterUnlock { vm.edit(card.id) } }) else null,
        color = card.color,
        kind = card.kind,
        pinned = card.pinned && !parcel,
        locked = card.locked,
        note = CardText.tileNote(card.note, card.kind, card.locked),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = { vm.openCard(card.id) }, onLongClick = onMenu),
    )
}

/** Runs an action, after the fingerprint or screen lock check when [card] is locked. */
@Composable
private fun rememberUnlock(card: Card, vm: WalletViewModel): (() -> Unit) -> Unit {
    val activity = LocalActivity.current
    val title = stringResource(R.string.unlock_prompt_title)
    return remember(card.locked, activity, title, vm) {
        { action ->
            if (!card.locked || activity == null) {
                action()
            } else {
                Biometrics.authenticate(activity, title, onSuccess = action, onError = { vm.message(R.string.message_unlock_failed) })
            }
        }
    }
}

/** The long-press menu as a bottom sheet with full-width rows. */
@Composable
private fun CardMenuSheet(card: Card, vm: WalletViewModel, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // Edit and Share show the number, so a locked card needs the same check as its code.
    val afterUnlock = rememberUnlock(card, vm)
    WalletSheet(onDismiss) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Monogram(card, Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Text(card.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(4.dp))
        if (!card.kind.parcel) {
            SheetRow(stringResource(if (card.pinned) R.string.menu_unpin else R.string.menu_keep_at_top), R.drawable.ic_star_filled) {
                onDismiss(); vm.togglePinned(card.id)
            }
        }
        SheetRow(stringResource(R.string.menu_pin_home), R.drawable.ic_add) { onDismiss(); vm.pinToHomeScreen(card.id) }
        SheetRow(stringResource(R.string.menu_edit), R.drawable.ic_edit) { onDismiss(); afterUnlock { vm.edit(card.id) } }
        SheetRow(stringResource(R.string.menu_share), R.drawable.ic_share) { onDismiss(); afterUnlock { vm.shareCard(card.id) } }
        SheetRow(stringResource(if (card.locked) R.string.menu_unlock else R.string.menu_lock), R.drawable.ic_lock) {
            onDismiss()
            when {
                card.locked -> afterUnlock { vm.toggleLocked(card.id) }
                Biometrics.available(context) -> vm.toggleLocked(card.id)
                else -> vm.message(R.string.message_no_screen_lock)
            }
        }
        SheetRow(stringResource(R.string.menu_delete), R.drawable.ic_close, color = colorResource(R.color.danger)) { onDismiss(); onDelete() }
    }
}

/** Everything that used to sit in the top bar, now one thumb-tap away. */
@Composable
private fun MoreSheet(vm: WalletViewModel, pickers: ImportPickers, onDismiss: () -> Unit) {
    WalletSheet(onDismiss) {
        SheetRow(stringResource(R.string.menu_add_return), R.drawable.ic_add) { onDismiss(); pickers.pickReturn() }
        SheetRow(stringResource(R.string.settings_google_wallet), R.drawable.ic_image) { onDismiss(); pickers.pickScreenshots() }
        SheetRow(stringResource(R.string.settings_pass_files), R.drawable.ic_file) { onDismiss(); pickers.pickFile() }
        SheetRow(stringResource(R.string.archive_title), R.drawable.ic_archive) { onDismiss(); vm.openArchive() }
        SheetRow(stringResource(R.string.settings_title), R.drawable.ic_settings) { onDismiss(); vm.openSettings() }
    }
}

@Composable
private fun BottomBar(query: String, onQuery: (String) -> Unit, onOpenFirst: () -> Unit, onMore: () -> Unit, onAdd: () -> Unit, modifier: Modifier) {
    val background = MaterialTheme.colorScheme.background
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.3f to background))
            .navigationBarsPadding()
            .imePadding()
            .padding(start = SCREEN_PADDING, end = SCREEN_PADDING, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(onClick = onMore, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_more), contentDescription = stringResource(R.string.action_more))
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.weight(1f).height(48.dp)) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(stringResource(R.string.search_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onOpenFirst() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }, modifier = Modifier.size(32.dp)) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_clear_search), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(onClick = onAdd, shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.action_add_card), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
            }
        }
    }
}

/** "5 min ago" style text for a past time. */
fun relativeTime(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
