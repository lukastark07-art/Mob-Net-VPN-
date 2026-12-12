package com.mobnet.vpn

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.net.VpnService
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

private val DarkBlue = Color(0xFF00194D)
private val BackgroundTop = Color(0xFF00143E)
private val BackgroundMiddle = Color(0xFF00215D)
private val NeonBlue = Color(0xFF0865FF)
private val GlobeBlue = Color(0xFF168AFF)
private val GlobeDeepBlue = Color(0xFF00318D)
private val ContinentColor = Color(0xFF00DDA5)
private val DownloadGreen = Color(0xFF00DDA5)
private val UploadRed = Color(0xFFFF3030)
private val White = Color.White

// Dados públicos de configuração de cada servidor.
// Não colocar passwords, tokens ou credenciais secretas nesta estrutura.
data class ServerConfig(
    val id: String = "",
    val name: String = "",
    val host: String = "",
    val port: Int = 0,
    val protocol: String = "",
    val sni: String = "",
    val payload: String = ""
)

class MainActivity : ComponentActivity() {

    private val vpnPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == RESULT_OK) {
                startVpnService()
            } else {
                Toast.makeText(
                    this,
                    "Autorização VPN recusada",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = NeonBlue,
                    background = BackgroundTop,
                    surface = DarkBlue
                )
            ) {
                VpnScreen(
                    onConnect = { connectVpn() },
                    onDisconnect = { disconnectVpn() }
                )
            }
        }
    }

    private fun connectVpn() {
        val intent = VpnService.prepare(this)

        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpnService()
        }
    }

    private fun startVpnService() {
        startService(Intent(this, MobVpnService::class.java))

        Toast.makeText(
            this,
            "Serviço VPN iniciado",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun disconnectVpn() {
        stopService(Intent(this, MobVpnService::class.java))

        Toast.makeText(
            this,
            "Serviço VPN encerrado",
            Toast.LENGTH_SHORT
        ).show()
    }
}

data class DailyUsage(
    val download: Long,
    val upload: Long,
    val available: Boolean
)

private fun readDailyUsage(context: Context): DailyUsage {
    val rx = TrafficStats.getUidRxBytes(Process.myUid())
    val tx = TrafficStats.getUidTxBytes(Process.myUid())

    if (rx < 0 || tx < 0) {
        return DailyUsage(0, 0, false)
    }

    val prefs = context.getSharedPreferences(
        "mob_net_daily_usage",
        Context.MODE_PRIVATE
    )

    val today = SimpleDateFormat(
        "yyyy-MM-dd",
        Locale.getDefault()
    ).format(Date())

    val savedDate = prefs.getString("date", "")
    var baseRx = prefs.getLong("base_rx", -1L)
    var baseTx = prefs.getLong("base_tx", -1L)

    if (savedDate != today ||
        baseRx < 0 ||
        baseTx < 0 ||
        rx < baseRx ||
        tx < baseTx
    ) {
        baseRx = rx
        baseTx = tx

        prefs.edit()
            .putString("date", today)
            .putLong("base_rx", baseRx)
            .putLong("base_tx", baseTx)
            .apply()
    }

    return DailyUsage(
        download = (rx - baseRx).coerceAtLeast(0),
        upload = (tx - baseTx).coerceAtLeast(0),
        available = true
    )
}

private fun formatData(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)

    return if (mb >= 1024) {
        String.format(Locale.getDefault(), "%.2f GB", mb / 1024)
    } else {
        String.format(Locale.getDefault(), "%.2f MB", mb)
    }
}

private suspend fun fetchPublicIp(): String =
    withContext(Dispatchers.IO) {
        try {
            val connection = URL("https://ipwho.is/")
                .openConnection() as HttpsURLConnection

            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val response = connection.inputStream
                .bufferedReader()
                .use { it.readText() }

            connection.disconnect()

            val json = JSONObject(response)

            if (json.optBoolean("success", false)) {
                val ip = json.optString("ip", "Desconhecido")
                val city = json.optString("city", "")
                val country = json.optString("country", "")
                "IP: $ip\nLocalização: $city, $country"
            } else {
                "Não foi possível obter o IP."
            }
        } catch (e: Exception) {
            "Erro ao verificar o IP. Verifica a Internet."
        }
    }

// Converte os documentos da coleção "servers" em configurações.
private fun listenToServers(
    onUpdate: (List<ServerConfig>) -> Unit,
    onError: (String) -> Unit
): ListenerRegistration {
    return FirebaseFirestore.getInstance()
        .collection("servers")
        .addSnapshotListener { snapshot, error ->

            if (error != null) {
                onError("Erro ao carregar servidores: ${error.localizedMessage}")
                return@addSnapshotListener
            }

            if (snapshot == null) {
                onUpdate(emptyList())
                return@addSnapshotListener
            }

            val result = snapshot.documents.mapNotNull { document ->
                val name = document.getString("name").orEmpty()
                val host = document.getString("host").orEmpty()
                val protocol = document.getString("protocol").orEmpty()

                val portValue = document.get("port")
                val port = when (portValue) {
                    is Number -> portValue.toInt()
                    is String -> portValue.toIntOrNull() ?: 0
                    else -> 0
                }

                ServerConfig(
                    id = document.id,
                    name = name,
                    host = host,
                    port = port,
                    protocol = protocol,
                    sni = document.getString("sni").orEmpty(),
                    payload = document.getString("payload").orEmpty()
                )
            }.filter {
                it.name.isNotBlank() &&
                it.protocol.isNotBlank()
            }

            onUpdate(result)
        }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var connected by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    var showLogs by remember { mutableStateOf(false) }
    var showIp by remember { mutableStateOf(false) }
    var showDaily by remember { mutableStateOf(false) }
    var showServer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    var servers by remember { mutableStateOf<List<ServerConfig>>(emptyList()) }
    var loadingServers by remember { mutableStateOf(true) }
    var firebaseError by remember { mutableStateOf("") }

    var server by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf("") }

    val selectedServer = servers.firstOrNull {
        it.name == server && it.protocol == protocol
    } ?: servers.firstOrNull { it.name == server }

    val availableProtocols = servers
        .map { it.protocol }
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()

    // Escuta alterações em tempo real na coleção "servers".
    DisposableEffect(Unit) {
        val registration = listenToServers(
            onUpdate = { updatedServers ->
                servers = updatedServers
                loadingServers = false
                firebaseError = ""

                if (updatedServers.isEmpty()) {
                    server = ""
                    protocol = ""
                } else {
                    val currentStillExists = updatedServers.any {
                        it.name == server && it.protocol == protocol
                    }

                    if (!currentStillExists) {
                        val first = updatedServers.first()
                        server = first.name
                        protocol = first.protocol
                    }
                }
            },
            onError = { message ->
                loadingServers = false
                firebaseError = message
            }
        )

        onDispose {
            registration.remove()
        }
    }

    var ipInfo by remember { mutableStateOf("A verificar...") }
    var ipLoading by remember { mutableStateOf(false) }
    var ipRefresh by remember { mutableIntStateOf(0) }

    var dailyUsage by remember {
        mutableStateOf(DailyUsage(0, 0, false))
    }
    var dailyRefresh by remember { mutableIntStateOf(0) }

    val logs = remember {
        mutableStateListOf("MOB Net VPN iniciado")
    }

    LaunchedEffect(connected) {
        while (connected) {
            delay(1000)
            elapsedSeconds++
        }
    }

    LaunchedEffect(showIp, ipRefresh) {
        if (showIp) {
            ipLoading = true
            ipInfo = fetchPublicIp()
            ipLoading = false
        }
    }

    LaunchedEffect(showDaily, dailyRefresh) {
        if (showDaily) {
            dailyUsage = withContext(Dispatchers.IO) {
                readDailyUsage(context)
            }
        }
    }

    val hours = elapsedSeconds / 3600
    val minutes = (elapsedSeconds % 3600) / 60
    val seconds = elapsedSeconds % 60

    val timer = String.format(
        Locale.getDefault(),
        "%02d:%02d:%02d",
        hours,
        minutes,
        seconds
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = DarkBlue
            ) {
                Spacer(Modifier.height(28.dp))

                Text(
                    "MOB NET VPN",
                    color = White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(20.dp)
                )

                HorizontalDivider(
                    color = White.copy(alpha = 0.15f)
                )

                DrawerOption(
                    icon = Icons.Default.Language,
                    title = "Verificação de IP",
                    color = NeonBlue
                ) {
                    scope.launch { drawerState.close() }
                    showIp = true
                }

                DrawerOption(
                    icon = Icons.Default.DataUsage,
                    title = "Consumo diário",
                    color = DownloadGreen
                ) {
                    scope.launch { drawerState.close() }
                    showDaily = true
                }

                DrawerOption(
                    icon = Icons.Default.History,
                    title = "Registos",
                    color = White
                ) {
                    scope.launch { drawerState.close() }
                    showLogs = true
                }
            }
        }
    ) {
        Scaffold(
            containerColor = BackgroundTop,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            "Mob Net VPN",
                            color = White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 21.sp
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    drawerState.open()
                                }
                            }
                        ) {
                            Icon(
                                Icons.Default.Menu,
                                contentDescription = "Menu",
                                tint = White
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = BackgroundTop
                    )
                )
            }
        ) { padding ->

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                BackgroundTop,
                                BackgroundMiddle,
                                BackgroundTop
                            )
                        )
                    )
            ) {
                val compact = maxHeight < 650.dp

                val globeSize = minOf(
                    maxWidth * 0.62f,
                    maxHeight * if (compact) 0.31f else 0.36f
                )

                val powerSize = if (compact) 88.dp else 104.dp
                val cardHeight = if (compact) 78.dp else 88.dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpeedIndicator(
                            value = "0 KB/s",
                            color = DownloadGreen,
                            icon = Icons.Default.ArrowDownward
                        )

                        SpeedIndicator(
                            value = "0 KB/s",
                            color = UploadRed,
                            icon = Icons.Default.ArrowUpward
                        )
                    }

                    Globe(
                        modifier = Modifier
                            .width(globeSize)
                            .height(globeSize)
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            timer,
                            color = White,
                            fontSize = if (compact) 24.sp else 28.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            if (connected) "Ligação iniciada" else "Desligado",
                            color = if (connected) {
                                DownloadGreen
                            } else {
                                White.copy(alpha = 0.7f)
                            },
                            fontSize = 13.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(0.82f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MenuCard(
                            icon = Icons.Default.LocationOn,
                            label = "Servidores",
                            value = if (loadingServers) {
                                "A carregar..."
                            } else {
                                server.ifBlank { "Indisponível" }
                            },
                            iconColor = UploadRed,
                            cardHeight = cardHeight,
                            modifier = Modifier.weight(1f)
                        ) {
                            showServer = true
                        }

                        MenuCard(
                            icon = Icons.Default.Settings,
                            label = "Configurações",
                            value = protocol.ifBlank { "Indisponível" },
                            iconColor = NeonBlue,
                            cardHeight = cardHeight,
                            modifier = Modifier.weight(1f)
                        ) {
                            showSettings = true
                        }
                    }

                    val powerColor by animateColorAsState(
                        targetValue = if (connected) {
                            DownloadGreen
                        } else {
                            DarkBlue
                        },
                        label = "Power color"
                    )

                    Button(
                        onClick = {
                            if (connected) {
                                onDisconnect()
                                connected = false
                                elapsedSeconds = 0
                                logs.add("VPN desligada")
                            } else if (selectedServer == null) {
                                Toast.makeText(
                                    context,
                                    "Não há servidor disponível.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                onConnect()
                                connected = true
                                elapsedSeconds = 0
                                logs.add(
                                    "Pedido de ligação: ${selectedServer.name} | " +
                                    "${selectedServer.protocol}"
                                )
                            }
                        },
                        modifier = Modifier.size(powerSize),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = powerColor
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            3.dp,
                            NeonBlue
                        ),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            Icons.Default.PowerSettingsNew,
                            contentDescription = "Ligar ou desligar",
                            tint = White,
                            modifier = Modifier.size(
                                if (compact) 42.dp else 50.dp
                            )
                        )
                    }
                }
            }
        }
    }
        if (showServer) {
        when {
            loadingServers -> {
                AlertDialog(
                    onDismissRequest = { showServer = false },
                    containerColor = DarkBlue,
                    title = {
                        Text("Servidores", color = White)
                    },
                    text = {
                        CircularProgressIndicator(color = NeonBlue)
                    },
                    confirmButton = {
                        TextButton(onClick = { showServer = false }) {
                            Text("Fechar", color = White)
                        }
                    }
                )
            }

            servers.isEmpty() -> {
                AlertDialog(
                    onDismissRequest = { showServer = false },
                    containerColor = DarkBlue,
                    title = {
                        Text("Servidores", color = White)
                    },
                    text = {
                        Text(
                            firebaseError.ifBlank {
                                "Nenhum servidor disponível no momento."
                            },
                            color = White
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { showServer = false }) {
                            Text("Fechar", color = DownloadGreen)
                        }
                    }
                )
            }

            else -> {
                AlertDialog(
                    onDismissRequest = { showServer = false },
                    containerColor = DarkBlue,
                    title = {
                        Text(
                            "Selecionar servidor",
                            color = White,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 350.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            servers.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            server = item.name
                                            protocol = item.protocol
                                            logs.add(
                                                "Servidor selecionado: ${item.name}"
                                            )
                                            showServer = false
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selectedServer?.id == item.id,
                                        onClick = {
                                            server = item.name
                                            protocol = item.protocol
                                            logs.add(
                                                "Servidor selecionado: ${item.name}"
                                            )
                                            showServer = false
                                        },
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = DownloadGreen,
                                            unselectedColor = White
                                        )
                                    )

                                    Spacer(Modifier.width(8.dp))

                                    Column {
                                        Text(
                                            item.name,
                                            color = White,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            item.protocol,
                                            color = DownloadGreen,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showServer = false }) {
                            Text("Fechar", color = DownloadGreen)
                        }
                    }
                )
            }
        }
    }

    if (showSettings) {
        if (availableProtocols.isEmpty()) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                containerColor = DarkBlue,
                title = {
                    Text("Protocolos", color = White)
                },
                text = {
                    Text(
                        if (loadingServers) {
                            "A carregar protocolos..."
                        } else {
                            "Nenhum protocolo disponível no Firestore."
                        },
                        color = White
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showSettings = false }) {
                        Text("Fechar", color = DownloadGreen)
                    }
                }
            )
        } else {
            SelectionDialog(
                title = "Selecionar protocolo",
                options = availableProtocols,
                selected = protocol,
                onSelect = { chosenProtocol ->
                    protocol = chosenProtocol

                    val matchingServer = servers.firstOrNull {
                        it.protocol == chosenProtocol
                    }

                    if (matchingServer != null) {
                        server = matchingServer.name
                    }

                    logs.add("Protocolo selecionado: $chosenProtocol")
                    showSettings = false
                },
                onDismiss = { showSettings = false }
            )
        }
    }

    if (showLogs) {
        AlertDialog(
            onDismissRequest = { showLogs = false },
            containerColor = DarkBlue,
            title = {
                Text("Registos", color = White)
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 350.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    logs.forEach { item ->
                        Text(
                            "• $item",
                            color = White,
                            modifier = Modifier.padding(vertical = 5.dp),
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        logs.clear()
                        logs.add("Registos limpos")
                    }
                ) {
                    Text("Limpar", color = DownloadGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogs = false }) {
                    Text("Fechar", color = White)
                }
            }
        )
    }

    if (showIp) {
        AlertDialog(
            onDismissRequest = { showIp = false },
            containerColor = DarkBlue,
            title = {
                Text("Verificação de IP", color = White)
            },
            text = {
                Column {
                    if (ipLoading) {
                        CircularProgressIndicator(color = NeonBlue)
                    } else {
                        Text(ipInfo, color = White)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ipRefresh++ }) {
                    Text("Atualizar", color = DownloadGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { showIp = false }) {
                    Text("Fechar", color = White)
                }
            }
        )
    }

    if (showDaily) {
        val total = dailyUsage.download + dailyUsage.upload

        AlertDialog(
            onDismissRequest = { showDaily = false },
            containerColor = DarkBlue,
            title = {
                Text("Consumo diário", color = White)
            },
            text = {
                Column {
                    if (!dailyUsage.available) {
                        Text(
                            "Não foi possível obter as estatísticas de tráfego.",
                            color = White
                        )
                    } else {
                        Text(
                            "Download: ${formatData(dailyUsage.download)}",
                            color = DownloadGreen
                        )

                        Spacer(Modifier.height(8.dp))

                        Text(
                            "Upload: ${formatData(dailyUsage.upload)}",
                            color = UploadRed
                        )

                        Spacer(Modifier.height(8.dp))

                        Text(
                            "Total: ${formatData(total)}",
                            color = White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        "Valores aproximados do tráfego desta aplicação.",
                        color = White.copy(alpha = 0.65f),
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { dailyRefresh++ }) {
                    Text("Atualizar", color = DownloadGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDaily = false }) {
                    Text("Fechar", color = White)
                }
            }
        )
    }
}
@Composable
private fun DrawerOption(
    icon: ImageVector,
    title: String,
    color: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = color
        )

        Spacer(Modifier.width(16.dp))

        Text(
            title,
            color = White,
            fontSize = 15.sp
        )
    }
}

@Composable
private fun SelectionDialog(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkBlue,
        title = {
            Text(
                title,
                color = White,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == option,
                            onClick = { onSelect(option) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = DownloadGreen,
                                unselectedColor = White
                            )
                        )

                        Spacer(Modifier.width(8.dp))

                        Text(
                            option,
                            color = White
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar", color = DownloadGreen)
            }
        }
    )
}

@Composable
private fun SpeedIndicator(
    value: String,
    color: Color,
    icon: ImageVector
) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp)
        )

        Spacer(Modifier.width(6.dp))

        Text(
            value,
            color = White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MenuCard(
    icon: ImageVector,
    label: String,
    value: String,
    iconColor: Color,
    cardHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(cardHeight),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = DarkBlue.copy(alpha = 0.85f)
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            NeonBlue.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(21.dp)
            )

            Spacer(Modifier.height(4.dp))

            Text(
                label,
                color = White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                value,
                color = DownloadGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun Globe(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val diameter = size.minDimension
        val left = (size.width - diameter) / 2
        val top = (size.height - diameter) / 2

        val globeRect = androidx.compose.ui.geometry.Rect(
            left,
            top,
            left + diameter,
            top + diameter
        )

        val globePath = Path().apply {
            addOval(globeRect)
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlobeBlue,
                    Color(0xFF0751C9),
                    GlobeDeepBlue
                ),
                center = Offset(
                    left + diameter * 0.35f,
                    top + diameter * 0.3f
                ),
                radius = diameter * 0.85f
            ),
            radius = diameter / 2,
            center = Offset(
                left + diameter / 2,
                top + diameter / 2
            )
        )

        clipPath(globePath) {
            val sx = diameter
            val sy = diameter

            val northAmerica = Path().apply {
                moveTo(left + sx * 0.12f, top + sy * 0.22f)
                lineTo(left + sx * 0.25f, top + sy * 0.12f)
                lineTo(left + sx * 0.40f, top + sy * 0.15f)
                lineTo(left + sx * 0.45f, top + sy * 0.25f)
                lineTo(left + sx * 0.37f, top + sy * 0.32f)
                lineTo(left + sx * 0.33f, top + sy * 0.43f)
                lineTo(left + sx * 0.24f, top + sy * 0.39f)
                lineTo(left + sx * 0.18f, top + sy * 0.31f)
                close()
            }

            val centralAmerica = Path().apply {
                moveTo(left + sx * 0.30f, top + sy * 0.40f)
                lineTo(left + sx * 0.39f, top + sy * 0.43f)
                lineTo(left + sx * 0.43f, top + sy * 0.51f)
                lineTo(left + sx * 0.37f, top + sy * 0.53f)
                close()
            }

            val southAmerica = Path().apply {
                moveTo(left + sx * 0.39f, top + sy * 0.52f)
                lineTo(left + sx * 0.50f, top + sy * 0.55f)
                lineTo(left + sx * 0.53f, top + sy * 0.66f)
                lineTo(left + sx * 0.47f, top + sy * 0.84f)
                lineTo(left + sx * 0.42f, top + sy * 0.75f)
                lineTo(left + sx * 0.40f, top + sy * 0.62f)
                close()
            }

            val europeAsia = Path().apply {
                moveTo(left + sx * 0.49f, top + sy * 0.20f)
                lineTo(left + sx * 0.62f, top + sy * 0.14f)
                lineTo(left + sx * 0.78f, top + sy * 0.19f)
                lineTo(left + sx * 0.88f, top + sy * 0.30f)
                lineTo(left + sx * 0.80f, top + sy * 0.39f)
                lineTo(left + sx * 0.70f, top + sy * 0.35f)
                lineTo(left + sx * 0.63f, top + sy * 0.43f)
                lineTo(left + sx * 0.54f, top + sy * 0.36f)
                close()
            }

            val africa = Path().apply {
                moveTo(left + sx * 0.53f, top + sy * 0.42f)
                lineTo(left + sx * 0.68f, top + sy * 0.42f)
                lineTo(left + sx * 0.70f, top + sy * 0.57f)
                lineTo(left + sx * 0.63f, top + sy * 0.76f)
                lineTo(left + sx * 0.56f, top + sy * 0.66f)
                lineTo(left + sx * 0.51f, top + sy * 0.53f)
                close()
            }

            val australia = Path().apply {
                moveTo(left + sx * 0.76f, top + sy * 0.69f)
                lineTo(left + sx * 0.86f, top + sy * 0.66f)
                lineTo(left + sx * 0.91f, top + sy * 0.74f)
                lineTo(left + sx * 0.84f, top + sy * 0.82f)
                lineTo(left + sx * 0.77f, top + sy * 0.78f)
                close()
            }

            listOf(
                northAmerica,
                centralAmerica,
                southAmerica,
                europeAsia,
                africa,
                australia
            ).forEach { path ->
                drawPath(
                    path = path,
                    color = ContinentColor
                )
            }
        }

        drawCircle(
            color = NeonBlue,
            radius = diameter / 2,
            center = Offset(
                left + diameter / 2,
                top + diameter / 2
            ),
            style = Stroke(width = 3.dp.toPx())
        )
    }
}
