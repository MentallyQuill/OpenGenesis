package org.opengenesis.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.opengenesis.core.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Carbon = Color(0xFF0A0B0C)
private val Graphite = Color(0xFF151719)
private val Gunmetal = Color(0xFF222529)
private val Hairline = Color(0xFF2A2E33)
private val BrushedSteel = Color(0xFF393D42)
private val Titanium = Color(0xFF858B92)
private val Silver = Color(0xFFC2C7CD)
private val Platinum = Color(0xFFF2F4F6)
private val ButtonRadius = RoundedCornerShape(6.dp)
private val CardRadius = RoundedCornerShape(10.dp)
private val clock = DateTimeFormatter.ofPattern("MMM d, HH:mm:ss").withZone(ZoneId.systemDefault())

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Carbon,
                    primary = Platinum,
                    onPrimary = Carbon,
                    surface = Graphite,
                    onSurface = Platinum
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = Carbon) { Demo() }
            }
        }
    }
}

@Composable
private fun Demo() {
    var scenario by remember { mutableStateOf(Scenario.NORMAL) }
    var started by remember { mutableStateOf<Instant?>(null) }
    var flow by remember { mutableStateOf<OwnerFlow?>(null) }
    var session by remember { mutableStateOf(Session()) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            delay(1000)
        }
    }

    Column(
        Modifier
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "OPENGENESIS  /  OFFLINE DEMO",
                color = Titanium,
                letterSpacing = 2.sp,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(2) {
                    Box(Modifier.width(44.dp).height(2.dp).background(Platinum, RoundedCornerShape(1.dp)))
                }
            }
        }

        val start = started
        if (start == null) {
            Image(
                painter = painterResource(R.drawable.gv70_silhouette_gray),
                contentDescription = "GV70 stylized silhouette",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 132.dp, max = 172.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Vehicle diagnostics", color = Platinum, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                Text("Simulated data only. No connection to Genesis.", color = Titanium, fontSize = 14.sp)
            }
            Text("TEST SCENARIO", color = Titanium, fontSize = 11.sp, letterSpacing = 1.6.sp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Scenario.entries.forEach { option ->
                    val selected = option == scenario
                    Button(
                        onClick = { scenario = option },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = ButtonRadius,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) Platinum else Gunmetal,
                            contentColor = if (selected) Carbon else Silver
                        ),
                        border = if (selected) null else BorderStroke(1.dp, Hairline)
                    ) {
                        Text(
                            if (selected) "Selected · ${option.label}" else option.label,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
            Button(
                onClick = {
                    val instant = Instant.now()
                    flow = OwnerFlow(DemoSignIn(scenario), DemoSource(scenario, instant)).apply { begin() }
                    started = instant
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = ButtonRadius,
                colors = ButtonDefaults.buttonColors(containerColor = Platinum, contentColor = Carbon)
            ) {
                Text("Simulate sign-in", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            val owner = requireNotNull(flow)
            var stage by remember(owner) { mutableStateOf(owner.stage) }
            Text("Scenario · ${scenario.label}", color = Titanium, fontSize = 13.sp)
            if (stage == Stage.VERIFY) {
                Text("Simulated verification", color = Platinum, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Text(
                    "No code was sent. Approve this demo to view synthetic vehicles.",
                    color = Silver,
                    fontSize = 14.sp
                )
                Button(
                    onClick = { owner.verify(); stage = owner.stage },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = ButtonRadius,
                    colors = ButtonDefaults.buttonColors(containerColor = Platinum, contentColor = Carbon)
                ) { Text("Approve demo", fontWeight = FontWeight.SemiBold) }
            } else if (stage == Stage.LIMITED) {
                Text("Sign-in rate limited. No automatic retry.", color = Silver)
            } else if (owner.vehicles().isEmpty()) {
                Text(
                    if (stage == Stage.EXPIRED) "Session expired. Sign in again." else "No enrolled vehicles.",
                    color = Silver
                )
            } else {
                Text("SELECT VEHICLE", color = Titanium, fontSize = 11.sp, letterSpacing = 1.6.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    owner.vehicles().forEach { vehicle ->
                        val active = session.selected == vehicle
                        OutlinedButton(
                            onClick = { session = owner.refresh(session.select(vehicle), Instant.now()) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = ButtonRadius,
                            border = BorderStroke(1.dp, if (active) Platinum else Hairline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) Gunmetal else Graphite,
                                contentColor = if (active) Platinum else Silver
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                if (active) "✓ ${vehicle.name.substringAfter("· ").trim()}" else vehicle.name.substringAfter("· ").trim(),
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
                if (session.selected != null) {
                    val report = session.report
                    if (report == null) {
                        Surface(
                            color = Graphite,
                            shape = CardRadius,
                            border = BorderStroke(1.dp, Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (scenario == Scenario.LIMITED) "Rate limited. No automatic retry."
                                else "Offline · Status unavailable",
                                color = Silver,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                report.rangeMiles?.let { "$it mi" } ?: "Range unknown",
                                color = Platinum,
                                fontSize = 40.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                report.battery?.let { "$it%" } ?: "—%",
                                color = Silver,
                                fontSize = 22.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        report.battery?.let { percent ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                repeat(2) {
                                    Box(Modifier.fillMaxWidth().height(2.5.dp).background(BrushedSteel, RoundedCornerShape(1.dp))) {
                                        Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(Platinum, RoundedCornerShape(1.dp)))
                                    }
                                }
                            }
                        }
                        Image(
                            painter = painterResource(R.drawable.gv70_silhouette_gray),
                            contentDescription = "GV70 stylized silhouette",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 148.dp, max = 184.dp)
                        )
                        val doorWord = when (report.locked) {
                            true -> "locked"
                            false -> "unlocked"
                            null -> "unknown"
                        }
                        val climateWord = when (report.climateOn) {
                            true -> "on"
                            false -> "off"
                            null -> "unknown"
                        }
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Titanium)) { append("Doors ") }
                                withStyle(SpanStyle(color = Platinum, fontWeight = FontWeight.SemiBold)) { append(doorWord) }
                                withStyle(SpanStyle(color = Titanium)) { append("  ·  Climate ") }
                                withStyle(SpanStyle(color = Platinum, fontWeight = FontWeight.SemiBold)) { append(climateWord) }
                            },
                            fontSize = 18.sp
                        )
                        Surface(
                            color = Graphite,
                            shape = CardRadius,
                            border = BorderStroke(1.dp, Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    when {
                                        report.observed == null -> "Report time unknown"
                                        report.freshAt(now) -> "Recent report"
                                        else -> "Stale report · Last known values"
                                    },
                                    color = Platinum,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "Observed " + (report.observed?.let(clock::format) ?: "Unknown"),
                                    color = Titanium,
                                    fontSize = 13.sp
                                )
                                Text(
                                    "Retrieved " + (session.retrieved?.let(clock::format) ?: "—"),
                                    color = Titanium,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        Button(
                            onClick = { session = owner.refresh(session, Instant.now()) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = ButtonRadius,
                            colors = ButtonDefaults.buttonColors(containerColor = Gunmetal, contentColor = Platinum),
                            border = BorderStroke(1.dp, Hairline)
                        ) {
                            Text("Refresh cached status")
                        }
                    }
                }
            }
            TextButton(
                onClick = {
                    owner.signOut()
                    session = session.select(null)
                    flow = null
                    started = null
                },
                colors = ButtonDefaults.textButtonColors(contentColor = Silver)
            ) {
                Text(if (stage == Stage.VERIFY) "Cancel" else "Sign out of demo")
            }
        }
    }
}
