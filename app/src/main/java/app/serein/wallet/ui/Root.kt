@file:OptIn(ExperimentalLayoutApi::class)

package app.serein.wallet.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import app.serein.wallet.LocalWalletHost
import app.serein.wallet.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectButtonVariant
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Messages
import app.serein.wallet.core.UserMessage
import app.serein.wallet.security.AppLock
import app.serein.wallet.work.Notifications
import kotlinx.coroutines.launch

@Composable
fun Root(model: WalletModel, activity: FragmentActivity) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            AppLock.locked -> LockScreen(activity)
            !model.onboarded -> Onboarding(model, activity)
            else -> Main(model, activity)
        }
    }
}

@Composable
private fun LockScreen(activity: FragmentActivity) {
    val canLock = remember { AppLock.canLock(activity) }
    val prompt = stringResource(R.string.lock_prompt)
    fun ask() = AppLock.authenticate(activity, prompt) { ok -> if (ok) AppLock.unlocked() }
    LaunchedEffect(Unit) { if (canLock) ask() }
    SecureScreen()
    val x = LocalExtra.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Gutter, vertical = 16.dp)) {
        Wordmark()
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(88.dp).clip(Shape).background(x.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = x.onAccent, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.lock_title).uppercase(uiLocale()), style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(10.dp))
        if (canLock) {
            Text(stringResource(R.string.lock_use), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.lock_unlock), onClick = { ask() }, icon = Icons.Filled.Lock)
        } else {
            Text(
                stringResource(R.string.lock_no_pin),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.continue_), onClick = { AppLock.unlocked() })
        }
    }
}

@Composable
private fun Onboarding(model: WalletModel, activity: FragmentActivity) {
    var step by remember { mutableStateOf(if (model.owner == null) 0 else 2) }
    val sender = LocalWalletHost.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    // Back leads from linking to the welcome. Once the wallet is linked there is no way back to a second sign-in.
    BackHandler(enabled = step == 1 && !busy) { step = 0; error = null }

    when (step) {
        0 -> OnbScreen(
            dock = {
                PrimaryButton(stringResource(R.string.onb_start), onClick = { step = 1 })
                // For anyone without a funded wallet (judges, the curious): every screen, nothing signed.
                SecondaryButton(stringResource(R.string.demo_try), onClick = { model.startDemo() }, icon = Icons.Filled.PlayArrow)
                Text(
                    stringResource(R.string.demo_try_why), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            Spacer(Modifier.height(12.dp))
            // The app's own mark, as on the home screen of the phone.
            Box(
                Modifier.size(72.dp).clip(Shape).background(colorResource(R.color.launcher_bg)).semantics { contentDescription = "Serein" },
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                buildAnnotatedString { append("SEREIN"); withStyle(SpanStyle(color = LocalExtra.current.accentText)) { append(".") } },
                style = MaterialTheme.typography.displayLarge,
            )
            Spacer(Modifier.height(4.dp))
            Tag(stringResource(R.string.onb_tagline))
            Spacer(Modifier.height(28.dp))
            Panel {
                OnbLine(Icons.Filled.Lock, stringResource(R.string.onb_keys_t), stringResource(R.string.onb_keys_d))
                PanelDivider(inset = 70.dp)
                OnbLine(Icons.Filled.Shield, stringResource(R.string.onb_checked_t), stringResource(R.string.onb_checked_d))
                PanelDivider(inset = 70.dp)
                OnbLine(Icons.Filled.VisibilityOff, stringResource(R.string.onb_private_t), stringResource(R.string.onb_private_d))
            }
        }
        1 -> OnbScreen(
            top = {
                IconButton(onClick = { step = 0; error = null }, enabled = !busy, modifier = Modifier.offset(x = (-12).dp).size(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(28.dp))
                }
                StepBars(1, total = 2, name = stringResource(R.string.onb_step_connect))
            },
            dock = {
                // Seeker Connect's own button: connects and signs in (Sign in with Solana) in one wallet trip.
                SeekerConnectButton(
                    variant = SeekerConnectButtonVariant.SIGN_IN,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    onClick = {
                        scope.launch {
                            busy = true
                            error = null
                            try {
                                model.connect(sender)
                                step = 2
                            } catch (e: Throwable) {
                                error = Messages.of(e)
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
                Text(
                    stringResource(if (busy) R.string.onb_link_waiting else R.string.onb_link_via), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.onb_link_title).uppercase(uiLocale()), style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.onb_link_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Panel {
                OnbLine(Icons.Filled.VerifiedUser, stringResource(R.string.onb_link_sign_t), stringResource(R.string.onb_link_sign))
                PanelDivider(inset = 70.dp)
                OnbLine(Icons.Filled.Visibility, stringResource(R.string.onb_link_read_t), stringResource(R.string.onb_link_read))
                PanelDivider(inset = 70.dp)
                OnbLine(Icons.Filled.TaskAlt, stringResource(R.string.onb_link_nothing_t), stringResource(R.string.onb_link_nothing))
            }
            error?.let { Spacer(Modifier.height(16.dp)); ErrorBox(it) }
        }
        else -> ProtectStep(model, activity)
    }
}

/** The first-run screens: what to read scrolls, the button to press stays at the bottom, under the thumb. */
@Composable
private fun OnbScreen(
    top: (@Composable ColumnScope.() -> Unit)? = null,
    dock: @Composable ColumnScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Gutter)) {
        if (top != null) Column(Modifier.fillMaxWidth().padding(top = 4.dp), content = top)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 14.dp),
            content = body,
        )
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = dock,
        )
    }
}

/** One line of a first-run panel: an icon in its square, a short title, what it means. */
@Composable
private fun OnbLine(icon: ImageVector, title: String, detail: String) {
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = x.accentText, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProtectStep(model: WalletModel, activity: FragmentActivity) {
    val canLock = remember { AppLock.canLock(activity) }
    var lock by remember { mutableStateOf(canLock) }
    var limit by remember { mutableStateOf<Double?>(500.0) }
    var reminder by remember { mutableStateOf(false) }
    // Refused notifications: the summary stays off, and a quiet line says why.
    var notifDenied by remember { mutableStateOf(false) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> reminder = ok; notifDenied = !ok }
    val x = LocalExtra.current

    OnbScreen(
        top = { Spacer(Modifier.height(8.dp)); StepBars(2, total = 2, name = stringResource(R.string.onb_step_protect)) },
        dock = {
            PrimaryButton(stringResource(R.string.onb_go), onClick = {
                model.setLock(lock && canLock)
                model.setLimit(limit)
                model.setReminder(reminder)
                AppLock.unlocked()
                model.finishOnboarding()
            })
        },
    ) {
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.onb_protect).uppercase(uiLocale()), style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(12.dp))
        // The wallet is linked and its signature checked: said in green, with the address upright.
        model.owner?.let { owner ->
            Row(
                Modifier.fillMaxWidth().clip(Shape).background(x.positive.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.onb_linked), style = MaterialTheme.typography.titleSmall, color = x.positive, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(Fmt.short(owner), style = mono(MaterialTheme.typography.bodyMedium))
            }
            Spacer(Modifier.height(16.dp))
        }
        // The whole line is the switch, so a screen reader says its name and whether it is on.
        Panel {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                ToggleRow(
                    stringResource(R.string.onb_lock), checked = lock, onChange = { lock = it }, enabled = canLock,
                    detail = stringResource(if (canLock) R.string.onb_lock_when else R.string.onb_lock_no_pin),
                )
            }
            PanelDivider()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                // Named and timed as in Alerts, where it can be changed.
                ToggleRow(
                    stringResource(R.string.al_morning), checked = reminder,
                    detail = stringResource(R.string.onb_digest_when, stringResource(R.string.hour_short, 9)),
                    onChange = { on ->
                        if (on && Build.VERSION.SDK_INT >= 33 && !Notifications.allowed(activity)) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else reminder = on
                    },
                )
                if (notifDenied) {
                    Spacer(Modifier.height(4.dp))
                    InfoLine(stringResource(R.string.onb_notif_off))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card {
            Text(stringResource(R.string.onb_limit), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.onb_limit_why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(100.0, 500.0, 1000.0, null).forEach { v ->
                    Choice(v?.let { Fmt.usdWhole(it) } ?: stringResource(R.string.limit_none), selected = limit == v, onClick = { limit = v })
                }
            }
        }
    }
}

@Composable
private fun Main(model: WalletModel, activity: FragmentActivity) {
    val route = model.stack.lastOrNull()
    BackHandler(enabled = route != null || model.tab != Tab.HOME) {
        if (!model.back()) model.tab = Tab.HOME
    }
    LaunchedEffect(model.owner) {
        if (model.activity.isEmpty()) model.refreshActivity()
    }
    if (route != null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (model.demo) DemoBanner(model)
            Box(Modifier.weight(1f)) { RouteScreen(model, route) }
        }
        return
    }
    Scaffold(
        topBar = { if (model.demo) DemoBanner(model, Modifier.statusBarsPadding()) },
        bottomBar = {

            val x = LocalExtra.current
            Column {
                HorizontalDivider(color = x.line)
                NavigationBar(containerColor = x.bar, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = model.tab == t,
                            onClick = { model.tab = t },
                            icon = { Icon(t.icon(), contentDescription = null, modifier = Modifier.size(26.dp)) },
                            label = { FitText(stringResource(t.label), MaterialTheme.typography.labelMedium, min = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = x.accent,
                                selectedIconColor = x.onAccent,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        // The keyboard covers the tab bar: the screen shrinks by what it hides beyond it, so nothing ends up under it.
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            when (model.tab) {
                Tab.HOME -> HomeScreen(model, activity)
                Tab.ASSETS -> AssetsScreen(model)
                Tab.ACTIVITY -> ActivityScreen(model)
                Tab.ALERTS -> AlertsScreen(model, activity)
                Tab.SECURITY -> SecurityScreen(model, activity)
            }
        }
    }
}

@Composable
private fun RouteScreen(model: WalletModel, route: Route) {
    when (route) {
        is Route.Send -> SendFlow(model, route.to, route.tokenKey)
        Route.Receive -> ReceiveScreen(model)
        is Route.Swap -> SwapScreen(model, route.mint)
        Route.Backup -> BackupScreen(model)
        Route.Licences -> LicencesScreen(model)
        Route.Check -> CheckScreen(model)
        Route.LinkCheck -> LinkCheckScreen(model)
        is Route.Token -> TokenScreen(model, route.key)
        is Route.Tx -> TxScreen(model, route.signature)
    }
}

/** Always on screen in the demo, so a simulated balance is never mistaken for a real one. */
@Composable
private fun DemoBanner(model: WalletModel, modifier: Modifier = Modifier) {
    val x = LocalExtra.current
    Row(
        modifier.fillMaxWidth().background(x.accent).padding(start = Gutter, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = x.onAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.demo_banner).uppercase(),
            style = MaterialTheme.typography.labelLarge, color = x.onAccent, modifier = Modifier.weight(1f),
        )
        val exitCd = stringResource(R.string.demo_exit_cd)
        TextButton(
            onClick = { model.exitDemo() },
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = exitCd },
        ) {
            Text(stringResource(R.string.demo_exit).uppercase(), style = MaterialTheme.typography.labelLarge, color = x.onAccent)
        }
    }
}

private fun Tab.icon(): ImageVector = when (this) {
    Tab.HOME -> Icons.Filled.Home
    Tab.ASSETS -> Icons.Filled.AccountBalanceWallet
    Tab.ACTIVITY -> Icons.Filled.ReceiptLong
    Tab.ALERTS -> Icons.Filled.Notifications
    Tab.SECURITY -> Icons.Filled.Shield
}

@Composable
fun ScreenColumn(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}
