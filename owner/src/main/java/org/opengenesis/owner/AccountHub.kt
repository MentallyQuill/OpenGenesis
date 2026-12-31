package org.opengenesis.owner

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opengenesis.core.Vehicle
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

internal enum class Service(val label: String, val make: String) {
    GENESIS("Genesis Connected Services", "Genesis"),
    HYUNDAI("Hyundai Bluelink", "Hyundai"),
    KIA("Kia Connect", "Kia");

    // Genesis must retain the 0.8 vehicle and credential keys.
    fun identity(email: String) = (if (this == GENESIS) "" else "${name.lowercase()}:us:") + email.trim().lowercase()
}

internal enum class Drive(val label: String) {
    UNKNOWN("Unverified"), GAS("Gasoline"), HEV("Hybrid"), PHEV("Plug-in hybrid"),
    EV("Electric"), DIESEL("Diesel"), FCEV("Hydrogen")
}

internal class Verification(val choices: String) {
    private val replies = ArrayBlockingQueue<String>(1)
    fun reply(value: String) { replies.offer(value) }
    fun waitForReply(): String = replies.poll(150, TimeUnit.SECONDS).orEmpty()
}

@Composable
internal fun VerificationDialog(request: Verification) {
    var code by remember(request) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { request.reply("") },
        title = { Text("Verify Kia Connect") },
        text = {
            if (request.choices == "CODE") OutlinedTextField(
                value = code, onValueChange = { code = it.filter(Char::isDigit).take(10) },
                visualTransformation = PasswordVisualTransformation(), singleLine = true,
                label = { Text("One-time code") })
            else Text("Choose where Kia should send your verification code.")
        },
        confirmButton = {
            if (request.choices == "CODE") TextButton(enabled = code.length >= 4, onClick = { request.reply(code); code = "" }) { Text("Verify") }
            else request.choices.split(",").filter { it == "SMS" || it == "EMAIL" }.forEach {
                TextButton(onClick = { request.reply(it) }) { Text(it) }
            }
        },
        dismissButton = { TextButton(onClick = { request.reply("") }) { Text("Cancel") } }
    )
}

@Composable
internal fun AccountHub(
    cars: List<Vehicle>, book: GarageBook, message: String?, open: (Vehicle) -> Unit,
    connect: (Service, String?) -> Unit, disconnect: (String) -> Unit, lock: () -> Unit
) {
    val accent = LocalAppearance.current.accent
    var accounts by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<Service?>(null) }
    var remove by remember { mutableStateOf<String?>(null) }
    var demo by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val groups = cars.groupBy { book.account(it.id) }
    val physical = cars.groupBy { book.prefs.getString("physical${it.id}", null) ?: it.id }
    Column(Modifier.fillMaxSize().appBackdrop(LocalAppearance.current).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OpenGenesisWordmark(Modifier.width(185.dp))
        Text("My Garage", fontSize = 30.sp, color = Platinum)
        if (message != null) Text(message, color = Color(0xFFFFB09A))
        if (cars.isNotEmpty()) {
            Text("${physical.size} vehicles · ${groups.size} accounts", color = Silver)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(null) + Service.entries).forEach { item ->
                    FilterChip(selected = filter == item, onClick = { filter = item },
                        label = { Text(item?.make ?: "All", color = if (filter == item) Color.Black else Silver) })
                }
            }
            physical.forEach { (key, entries) ->
                val visible = entries.filter { filter == null || book.service(it.id) == filter }
                if (visible.isEmpty()) return@forEach
                val preferred = remember(key, revision) { book.prefs.getString("preferred$key", null) }
                Column(Modifier.fillMaxWidth().background(Color(0xFF191E24), RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(book.vinLabel(visible.first()), color = Titanium, fontSize = 12.sp)
                    if (entries.size > 1) Text("Shared vehicle · choose the authorizing account. Existing schedules stay with their original account.", color = Silver)
                    visible.sortedByDescending { it.id == preferred }.forEach { car ->
                        val id = car.id
                        Column(Modifier.fillMaxWidth().clickable { open(car) }.padding(vertical = 8.dp)) {
                            if (book.appearance(id).complete && !book.conflict(id)) {
                                Image(vehicleArtwork(id, 640), contentDescription = null,
                                    modifier = Modifier.fillMaxWidth().height(88.dp))
                            }
                            Text(book.name(car), color = Platinum, fontSize = 19.sp)
                            Text("${book.service(id).label} · ${book.accountLabel(id)}", color = Silver)
                            Text((book.drive(id).label + if (book.conflict(id)) " · Review profile" else " · Open vehicle ›"), color = accent)
                        }
                        if (entries.size > 1) TextButton(onClick = {
                            val defaultId = book.prefs.getString("default", null)
                            val edit = book.prefs.edit().putString("preferred$key", id)
                            if (entries.any { it.id == defaultId }) edit.putString("default", id)
                            edit.apply()
                            revision++
                        }) { Text(if (id == preferred) "Preferred account" else "Prefer this account", color = accent) }
                    }
                }
            }
            TextButton(onClick = { accounts = !accounts }) { Text(if (accounts) "Hide accounts" else "Manage connected accounts", color = accent) }
            if (accounts) groups.forEach { (account, entries) ->
                val id = entries.first().id
                var alias by remember(account) { mutableStateOf(book.prefs.getString("alias$account", null).orEmpty()) }
                Text("${book.service(id).label} · ${book.accountLabel(id)}", color = Platinum)
                Text(if (Vault(CarContext(androidx.compose.ui.platform.LocalContext.current, id)).hasCredentials())
                    "Saved on this device" else "Session only", color = Titanium)
                OutlinedTextField(alias, { alias = it.take(32) }, label = { Text("Account nickname") }, singleLine = true,
                    colors = garageFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { book.prefs.edit().putString("alias$account", alias.trim()).apply(); revision++ }) { Text("Rename", color = accent) }
                    TextButton(onClick = { connect(book.service(id), account) }) { Text("Reconnect", color = accent) }
                    TextButton(onClick = { remove = account }) { Text("Disconnect", color = Color(0xFFFFB09A)) }
                }
            }
        }
        Text("Connect a US account", color = Platinum, fontSize = 18.sp)
        Service.entries.forEach { service ->
            OutlinedButton(onClick = { connect(service, null) }, modifier = Modifier.fillMaxWidth()) {
                Text("＋  ${service.label}", color = accent)
            }
        }
        Text("Hyundai and Kia support is experimental. Each vehicle uses its own connected service.", color = Titanium, fontSize = 13.sp)
        TextButton(onClick = { demo = true }) { Text("Explore sample vehicles", color = accent) }
        if (cars.isNotEmpty()) TextButton(onClick = lock) { Text("Lock garage", color = Silver) }
    }
    if (demo) CustomProfileDialog(null, book, { demo = false }) {}
    remove?.let { account ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text(groups[account]?.firstOrNull()?.let {
                "Disconnect ${book.service(it.id).make} · ${book.accountLabel(it.id)}?"
            } ?: "Disconnect account?") },
            text = { Text("This clears the account’s saved login, local vehicle profiles, schedules, history and widget links on this device. Check pending charge resets first. Other accounts stay connected.") },
            confirmButton = { TextButton(onClick = { remove = null; disconnect(account); revision++ }) { Text("Disconnect") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Cancel") } })
    }
}

@Composable
internal fun garageFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Platinum, unfocusedTextColor = Platinum, focusedLabelColor = Silver,
    unfocusedLabelColor = Silver, unfocusedBorderColor = Titanium, focusedBorderColor = LocalAppearance.current.accent)
