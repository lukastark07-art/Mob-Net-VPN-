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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

class MainActivity : ComponentActivity() {

    private var vpnAuthorized = false

    private val vpnPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == RESULT_OK) {
                vpnAuthorized = true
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

        vpnAuthorized = VpnService.prepare(this) == null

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
            vpnAuthorized = true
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
            connection.requestMethod = "GET"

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
            "Erro ao verificar o IP. Verifica a ligação à Internet."
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current

    var connected by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    var showLogs by remember { mutableStateOf(false) }
    var showIp by remember { mutableStateOf(false) }
    var showDaily by remember { mutableStateOf(false) }
    var showServer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    var server by remember { mutableStateOf("SSH Server 01") }
    var protocol by remember { mutableStateOf("SSH Tunnel") }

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
                    showIp = true
                }

                DrawerOption(
                    icon = Icons.Default.DataUsage,
                    title = "Consumo diário",
                    color = DownloadGreen
                ) {
                    showDaily = true
                }

                DrawerOption(
                    icon = Icons.Default.History,
                    title = "Registos",
                    color = White
                ) {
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
                                // O menu é apresentado pelo drawer.
                            }
                        ) {
                            Icon(
                                Icons.Default.Menu,
                                contentDescription = "Menu",
                                tint = White
                            )
                        }
                    },
                    actions = {
                        Row(
                            modifier = Modifier
                                .clickable { showLogs = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Registos",
                                color = White,
                                fontSize = 13.sp
                            )

                            Icon(
                                Icons.Default.ChevronRight,
                                contentDescription = "Abrir registos",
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

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                BackgroundTop,
                                BackgroundMiddle,
                                BackgroundTop
                            )
                        )
                    )
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SpeedIndicator(
                        title = "Download",
                        value = "0 KB/s",
                        color = DownloadGreen,
                        icon = Icons.Default.ArrowDownward
                    )

                    SpeedIndicator(
                        title = "Upload",
                        value = "0 KB/s",
                        color = UploadRed,
                        icon = Icons.Default.ArrowUpward
                    )
                }

                Spacer(Modifier.height(24.dp))

                Globe(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .aspectRatio(1f)
                )

                Spacer(Modifier.height(18.dp))

                Text(
                    timer,
                    color = White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    if (connected) "Ligação iniciada" else "Desligado",
                    color = if (connected) DownloadGreen else White.copy(alpha = 0.7f),
                    fontSize = 14.sp
                )

                Spacer(Modifier.height(26.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(0.9f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MenuCard(
                        icon = Icons.Default.LocationOn,
                        label = "Servidores",
                        value = server,
                        iconColor = UploadRed,
                        modifier = Modifier.weight(1f)
                    ) {
                        showServer = true
                    }

                    MenuCard(
                        icon = Icons.Default.Settings,
                        label = "Configurações",
                        value = protocol,
                        iconColor = NeonBlue,
                        modifier = Modifier.weight(1f)
                    ) {
                        showSettings = true
                    }
                }

                Spacer(Modifier.height(32.dp))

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
                        } else {
                            onConnect()
                            connected = true
                            elapsedSeconds = 0
                            logs.add(
                                "Pedido de ligação: $server | $protocol"
                            )
                        }
                    },
                    modifier = Modifier.size(112.dp),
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
                        modifier = Modifier.size(54.dp)
                    )
                }

                Spacer(Modifier.height(36.dp))
            }
        }
    }

    if (showServer) {
        SelectionDialog(
            title = "Selecionar servidor",
            options = listOf(
                "SSH Server 01",
                "SSH Server 02",
                "SSH Server 03"
            ),
            selected = server,
            onSelect = {
                server = it
                logs.add("Servidor selecionado: $it")
                showServer = false
            },
            onDismiss = { showServer = false }
        )
    }

    if (showSettings) {
        SelectionDialog(
            title = "Selecionar protocolo",
            options = listOf(
                "SSH Tunnel",
                "V2Ray",
                "UDP"
            ),
            selected = protocol,
            onSelect = {
                protocol = it
                logs.add("Protocolo selecionado: $it")
                showSettings = false
            },
            onDismiss = { showSettings = false }
        )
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
                        CircularProgressIndicator(
                            color = NeonBlue
                        )
                    } else {
                        Text(
                            ipInfo,
                            color = White
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { ipRefresh++ }
                ) {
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
        val total = dailyUsage
