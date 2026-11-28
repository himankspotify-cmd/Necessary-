package com.example.applock

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ---- Edit these ----
const val TARGET_PACKAGE = "com.instagram.android"          // the ONE app this opens
val QUESTION_LINES = listOf("Is it worth", "Himank?")      // two small lines

class MainActivity : ComponentActivity() {
    private var gateOn by mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        gateOn = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        setContent {
            var stage by remember { mutableStateOf(0) }   // 0 black, 1 question
            LaunchedEffect(Unit) { delay(1200); stage = 1 }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AnimatedContent(
                    stage,
                    transitionSpec = { fadeIn(tween(700)) togetherWith fadeOut(tween(400)) },
                    label = "s"
                ) { s ->
                    when (s) {
                        1 -> Question(onYes = { openTarget() }, gateOn = gateOn, onSetup = { openGateSettings() })
                        else -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun openGateSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: Exception) {
            Toast.makeText(this, "Open Settings > Notification access", Toast.LENGTH_LONG).show()
        }
    }

    private fun openTarget() {
        val i = packageManager.getLaunchIntentForPackage(TARGET_PACKAGE)
        if (i == null) {
            Toast.makeText(this, "App not installed", Toast.LENGTH_SHORT).show()
            finishAndRemoveTask()
        } else {
            startActivity(i)
            finishAndRemoveTask()
        }
    }
}

@Composable
private fun Question(onYes: () -> Unit, gateOn: Boolean, onSetup: () -> Unit) {
    Box(
        Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().padding(horizontal = 28.dp)
            .drawBehind {
                val c = Offset(size.width / 2, size.height * 0.4f)
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), center = c, radius = size.width),
                    radius = size.width, center = c
                )
            }
    ) {
        if (!gateOn) {
            Text(
                "Tap to turn on notification gate",
                Modifier.align(Alignment.TopCenter).padding(top = 8.dp).clickable { onSetup() }.padding(12.dp),
                color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp
            )
        }
        Column(
            Modifier.align(Alignment.Center).padding(bottom = 80.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            QUESTION_LINES.forEach { line ->
                Text(
                    line,
                    style = TextStyle(
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-1).sp,
                        textAlign = TextAlign.Center,
                        brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.6f))),
                        shadow = Shadow(Color.White.copy(alpha = 0.22f), Offset(0f, 6f), 30f)
                    ),
                    maxLines = 1, softWrap = false
                )
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp)) { SlideToYes(onYes) }
    }
}

/**
 * Knob starts at the far left with "Yes" just ahead of it. "Yes" slides with the knob and fades letter by letter at the end.
 * Tracks the finger 1:1, uses release velocity to decide, and finishes (or returns) with a spring.
 */
@Composable
private fun SlideToYes(onYes: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val knob = 64.dp
    val pad = 6.dp
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(
        if (pressed) 0.94f else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press"
    )

    BoxWithConstraints(Modifier.fillMaxWidth().height(76.dp)) {
        val maxPx = with(density) { (maxWidth - knob - pad * 2).toPx() }
        val x = remember { Animatable(0f) }
        val knobPx = with(density) { (knob + pad).toPx() }
        val progress = (x.value / maxPx).coerceIn(0f, 1f)

        Box(
            Modifier.matchParentSize()
                .drawBehind {
                    val c = Offset(knobPx + x.value, size.height / 2)
                    val r = 80.dp.toPx()
                    val a = 0.20f + 0.18f * progress
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = a), Color.White.copy(alpha = a * 0.3f), Color.Transparent),
                            center = c, radius = r
                        ),
                        radius = r, center = c
                    )
                }
                .clip(RoundedCornerShape(38.dp))
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.04f))))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.08f))), RoundedCornerShape(38.dp))
        )

        // "Yes" rides just ahead of the pill's right edge and slides with it.
        // Near the end of the track the letters fade out one by one (last letter first).
        val letters = listOf("Y" to 13.dp, "e" to 11.dp, "s" to 9.dp)
        val gapPx = with(density) { 10.dp.toPx() }
        val spacing = with(density) { 3.dp.toPx() }
        val fadeZone = with(density) { 26.dp.toPx() }
        val trackEnd = with(density) { maxWidth.toPx() - 12.dp.toPx() }
        var cursor = knobPx + x.value + gapPx
        letters.forEach { (ch, w) ->
            val wPx = with(density) { w.toPx() }
            val pos = cursor
            val alpha = ((trackEnd - (pos + wPx)) / fadeZone).coerceIn(0f, 1f)
            cursor += wPx + spacing
            Text(
                ch, Modifier.align(Alignment.CenterStart).offset { IntOffset(pos.roundToInt(), 0) },
                color = Color.White.copy(alpha = alpha), fontSize = 20.sp, fontWeight = FontWeight.SemiBold
            )
        }

        val pillWidth = with(density) { (knob.toPx() + x.value).toDp() }
        Box(
            Modifier.align(Alignment.CenterStart).padding(start = pad)
                .graphicsLayer { scaleY = press }
                .width(pillWidth).height(knob)
                .shadow(20.dp, CircleShape, ambientColor = Color.White.copy(alpha = 0.9f), spotColor = Color.White.copy(alpha = 0.7f))
                .clip(CircleShape).background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE6E6EC))))
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d).coerceIn(0f, maxPx)) } },
                    onDragStarted = { pressed = true },
                    onDragStopped = { v ->
                        pressed = false
                        scope.launch {
                            val projected = x.value + v * 0.2f
                            if (projected > maxPx * 0.6f) {
                                x.animateTo(maxPx, spring(0.85f, Spring.StiffnessMediumLow), v)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onYes()
                            } else {
                                x.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), v)
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.CenterEnd
        ) { Box(Modifier.size(knob), contentAlignment = Alignment.Center) { Text("›", color = Color(0xFF111111), fontSize = 32.sp, fontWeight = FontWeight.Bold) } }
    }
}

/**
 * Catches Instagram's notifications, removes them, and posts an identical copy from this app.
 * Tapping the copy opens MainActivity (the question screen) instead of Instagram.
 */
class GateService : NotificationListenerService() {
    private val channelId = "gate"

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != TARGET_PACKAGE) return
        if (sbn.isOngoing) return
        // Never remove the original unless we are allowed to post the copy.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        if (title == null && text == null && big == null) return

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Instagram", NotificationManager.IMPORTANCE_HIGH)
        )

        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(
            this, sbn.key.hashCode(), open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val b = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text ?: big)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setWhen(sbn.postTime)
            .setShowWhen(true)
        if (big != null) b.setStyle(Notification.BigTextStyle().bigText(big))

        nm.notify(sbn.key.hashCode(), b.build())
        cancelNotification(sbn.key)
    }
}
