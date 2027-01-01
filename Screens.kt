package com.myvault.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import java.math.BigDecimal
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Gold = Color(0xFFD4AF37)
private val Black = Color(0xFF101010)
private val Panel = Color(0xFF1B1B1B)

private val BlackGold = darkColorScheme(
    primary = Gold, onPrimary = Black, background = Black, onBackground = Color.White,
    surface = Black, onSurface = Color.White, surfaceVariant = Panel,
    onSurfaceVariant = Color.LightGray, secondaryContainer = Gold,
    onSecondaryContainer = Black, surfaceContainer = Panel,
    surfaceContainerHigh = Panel, surfaceContainerHighest = Panel, outline = Color.Gray
)

@Composable
fun MyVaultApp(vm: VaultViewModel, activity: FragmentActivity) {
    MaterialTheme(colorScheme = BlackGold) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding()) {
                if (vm.data == null) LockScreen(vm, activity) else Home(vm, activity)
            }
        }
    }
}

@Composable
private fun Field(
    label: String, value: String, secret: Boolean = false,
    type: KeyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun LockScreen(vm: VaultViewModel, activity: FragmentActivity) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val setup = !vm.hasVault
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Text("MyVault", color = Gold, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Text("YOUR PRIVATE DIGITAL VAULT", color = Color.LightGray, fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
        Field("Master Password", password, secret = true) { password = it }
        if (setup) {
            Field("Confirm (for a new vault)", confirm, secret = true) { confirm = it }
            Text("At least 10 characters. If you forget it, your data cannot be recovered.",
                color = Color.Gray, fontSize = 12.sp)
        }
        Button(
            onClick = { if (setup) vm.create(password) else vm.unlock(password) },
            enabled = !vm.busy && if (setup) password.length >= 10 && password == confirm
                else password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (setup) "Create MyVault" else "Unlock MyVault", fontWeight = FontWeight.Bold) }
        if (setup) OutlinedButton(
            onClick = { vm.restore(activity, password) },
            enabled = !vm.busy && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Continue with Google and restore") }
        else if (Bio.enabled(activity)) OutlinedButton(
            onClick = { Bio.unlock(activity) { vm.unlockWithKey(it) } },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Use fingerprint") }
        if (vm.busy) CircularProgressIndicator()
        if (vm.message.isNotEmpty()) Text(vm.message, color = Gold)
        Text("Your privacy. Your control.", color = Color.Gray, fontSize = 12.sp)
    }
}

@Composable
private fun Home(vm: VaultViewModel, activity: FragmentActivity) {
    var tab by remember { mutableIntStateOf(0) }
    val names = listOf("Passwords", "Finance", "Settings")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("MyVault", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.lock() }) { Text("Lock") }
        }
        TabRow(selectedTabIndex = tab) {
            names.forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) }
        }
        if (vm.message.isNotEmpty()) Text(vm.message, color = Gold, modifier = Modifier.padding(16.dp))
        when (tab) {
            0 -> Passwords(vm)
            1 -> Finance(vm)
            else -> Settings(vm, activity)
        }
    }
}

@Composable
private fun Item(title: String, sub: String, end: String = "", onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(sub, color = Color.Gray, fontSize = 13.sp)
            }
            Text(end, color = Gold)
        }
    }
}

private fun generatePassword(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%&*?"
    val r = SecureRandom()
    return (1..18).map { chars[r.nextInt(chars.length)] }.joinToString("")
}

private fun copySecret(c: Context, value: String) {
    val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("password", value)
    if (Build.VERSION.SDK_INT >= 24) {
        clip.description.extras = PersistableBundle().apply {
            val flag = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE
                else "android.content.extra.IS_SENSITIVE"
            putBoolean(flag, true)
        }
    }
    cm.setPrimaryClip(clip)
    // Best effort: clears after 30 seconds while the app process is alive.
    if (Build.VERSION.SDK_INT >= 28) {
        Handler(Looper.getMainLooper()).postDelayed({ cm.clearPrimaryClip() }, 30_000)
    }
}

@Composable
private fun Passwords(vm: VaultViewModel) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Login?>(null) }
    val all = vm.data?.logins.orEmpty()
    val shown = all.filter {
        it.title.contains(query, true) || it.username.contains(query, true)
    }.sortedBy { it.title.lowercase() }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Search", query) { query = it }
        Button(
            onClick = { editing = Login(UUID.randomUUID().toString(), "", "", "", "", 0) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Add password") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { Item(it.title, it.username) { editing = it } }
        }
    }
    editing?.let { e -> LoginDialog(vm, e) { editing = null } }
}

@Composable
private fun LoginDialog(vm: VaultViewModel, login: Login, close: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var title by remember { mutableStateOf(login.title) }
    var user by remember { mutableStateOf(login.username) }
    var pass by remember { mutableStateOf(login.password) }
    var notes by remember { mutableStateOf(login.notes) }
    var show by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Password") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field("Title", title) { title = it }
                Field("Username or email", user) { user = it }
                Field("Password", pass, secret = !show, type = KeyboardType.Password) { pass = it }
                Row {
                    TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") }
                    TextButton(onClick = { pass = generatePassword() }) { Text("Generate") }
                    TextButton(onClick = { copySecret(context, pass) }) { Text("Copy") }
                }
                Field("Notes or website", notes) { notes = it }
                if (login.updated > 0) TextButton(onClick = { vm.delete(login.id); close() }) {
                    Text("Delete", color = Color.Red)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && pass.isNotEmpty(), onClick = {
                vm.put(Login(login.id, title.trim(), user.trim(), pass, notes, System.currentTimeMillis()))
                close()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

private fun rupees(paise: Long) = "₹" + BigDecimal.valueOf(paise, 2).toPlainString()

private fun toPaise(s: String): Long? = runCatching {
    BigDecimal(s.trim()).movePointRight(2).longValueExact()
}.getOrNull()?.takeIf { it in 1..100_000_000_000L }

@Composable
private fun Finance(vm: VaultViewModel) {
    var editing by remember { mutableStateOf<Txn?>(null) }
    val all = vm.data?.txns.orEmpty().sortedByDescending { it.date }
    val monthFormat = SimpleDateFormat("yyyyMM", Locale.US)
    val month = monthFormat.format(Date())
    val thisMonth = all.filter { monthFormat.format(Date(it.date)) == month }
    val income = thisMonth.filter { it.income }.sumOf { it.paise }
    val spent = thisMonth.filterNot { it.income }.sumOf { it.paise }
    val balance = all.sumOf { if (it.income) it.paise else -it.paise }
    val day = SimpleDateFormat("d MMM yyyy", Locale.getDefault())

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Balance: ${rupees(balance)}", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("This month: +${rupees(income)}  −${rupees(spent)}", color = Color.LightGray)
        Button(
            onClick = {
                editing = Txn(UUID.randomUUID().toString(), 0, false, "", "", System.currentTimeMillis(), 0)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Add transaction") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(all, key = { it.id }) {
                Item(it.category, "${day.format(Date(it.date))}  ${it.note}",
                    (if (it.income) "+" else "−") + rupees(it.paise)) { editing = it }
            }
        }
    }
    editing?.let { e -> TxnDialog(vm, e) { editing = null } }
}

@Composable
private fun TxnDialog(vm: VaultViewModel, txn: Txn, close: () -> Unit) {
    var amount by remember {
        mutableStateOf(if (txn.paise > 0) BigDecimal.valueOf(txn.paise, 2).toPlainString() else "")
    }
    var income by remember { mutableStateOf(txn.income) }
    var category by remember { mutableStateOf(txn.category) }
    var note by remember { mutableStateOf(txn.note) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Transaction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!income, { income = false }, label = { Text("Expense") })
                    FilterChip(income, { income = true }, label = { Text("Income") })
                }
                Field("Amount (₹)", amount, type = KeyboardType.Decimal) { amount = it }
                Field("Category", category) { category = it }
                Field("Note", note) { note = it }
                if (txn.updated > 0) TextButton(onClick = { vm.delete(txn.id); close() }) {
                    Text("Delete", color = Color.Red)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = toPaise(amount) != null && category.isNotBlank(), onClick = {
                vm.put(Txn(txn.id, toPaise(amount)!!, income, category.trim(), note.trim(),
                    txn.date, System.currentTimeMillis()))
                close()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

@Composable
private fun Settings(vm: VaultViewModel, activity: FragmentActivity) {
    var bio by remember { mutableStateOf(Bio.enabled(activity)) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (Bio.available(activity)) Button(
            onClick = {
                if (bio) { Bio.disable(activity); bio = false }
                else vm.key?.let { Bio.enable(activity, it) { bio = true } }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (bio) "Turn off fingerprint unlock" else "Turn on fingerprint unlock") }
        Text("Cloud sync: ${vm.email ?: "signed out"}", color = Color.LightGray)
        if (vm.email == null) {
            Button(onClick = { vm.signIn(activity) }, enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth()) { Text("Continue with Google") }
        } else {
            Button(onClick = { vm.sync() }, enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth()) { Text("Sync now") }
            TextButton(onClick = { vm.signOut() }) { Text("Sign out") }
        }
        if (vm.busy) CircularProgressIndicator()
        Text("Only encrypted data is uploaded. The vault locks when you leave the app.",
            color = Color.Gray, fontSize = 12.sp)
    }
}
