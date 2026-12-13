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
import kotlinx.coroutines.launch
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
@Composable
fun VpnScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isConnected by remember { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var connectionSeconds by remember { mutableIntStateOf(0) }

    var selectedServer by remember {
        mutableStateOf<ServerConfig?>(null)
    }

    var servers by remember {
        mutableStateOf<List<ServerConfig>>(emptyList())
    }

    var showServerDialog by remember {
        mutableStateOf(false)
    }

    var showDrawer by remember {
        mutableStateOf(false)
    }

    var showIpDialog by remember {
        mutableStateOf(false)
    }

    var showUsageDialog by remember {
        mutableStateOf(false)
    }

    var showLogsDialog by remember {
        mutableStateOf(false)
    }

    var showAdminDialog by remember {
        mutableStateOf(false)
    }

    var showAboutDialog by remember {
        mutableStateOf(false)
    }

    var publicIp by remember {
        mutableStateOf("A verificar...")
    }

    var dailyUsage by remember {
        mutableStateOf(DailyUsage(0, 0, false))
    }

    var downloadSpeed by remember {
        mutableStateOf("0 KB/s")
    }

    var uploadSpeed by remember {
        mutableStateOf("0 KB/s")
    }

    var logs by remember {
        mutableStateOf(listOf("MOB Net VPN iniciado."))
    }

    DisposableEffect(Unit) {
        val registration = listenToServers(
            onUpdate = { updatedServers ->
                servers = updatedServers

                if (selectedServer == null) {
                    selectedServer = updatedServers.firstOrNull()
                } else {
                    selectedServer = updatedServers.find {
                        it.id == selectedServer?.id
                    } ?: updatedServers.firstOrNull()
                }
            },
            onError = { message ->
                logs = logs + message
            }
        )

        onDispose {
            registration.remove()
        }
    }

    LaunchedEffect(isConnected) {
        while (isConnected) {
            delay(1000)
            connectionSeconds++
        }
    }

    LaunchedEffect(Unit) {
        var previousDownload = TrafficStats.getUidRxBytes(Process.myUid())
        var previousUpload = TrafficStats.getUidTxBytes(Process.myUid())

        while (true) {
            delay(1000)

            val currentDownload =
                TrafficStats.getUidRxBytes(Process.myUid())

            val currentUpload =
                TrafficStats.getUidTxBytes(Process.myUid())

            if (currentDownload >= 0 && currentUpload >= 0) {
                val downloadDifference =
                    (currentDownload - previousDownload).coerceAtLeast(0)

                val uploadDifference =
                    (currentUpload - previousUpload).coerceAtLeast(0)

                downloadSpeed = formatSpeed(downloadDifference)
                uploadSpeed = formatSpeed(uploadDifference)

                previousDownload = currentDownload
                previousUpload = currentUpload
            }

            dailyUsage = readDailyUsage(context)
        }
    }

    val connectionColor by animateColorAsState(
        targetValue = when {
            isConnected -> DownloadGreen
            isConnecting -> UploadRed
            else -> NeonBlue
        },
        label = "connectionColor"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        BackgroundTop,
                        BackgroundMiddle,
                        DarkBlue
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = 18.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { showDrawer = true }
                ) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = "Menu",
                        tint = White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "MOB NET",
                        color = White,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )

                    Text(
                        text = "VPN",
                        color = ContinentColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 5.sp
                    )
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            publicIp = fetchPublicIp()
                            showIpDialog = true
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = "IP",
                        tint = White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = when {
                    isConnected -> "CONNECTED"
                    isConnecting -> "CONNECTING"
                    else -> "READY TO CONNECT"
                },
                color = connectionColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp, max = 290.dp),
                contentAlignment = Alignment.Center
            ) {
                Globe(
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .aspectRatio(1f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SpeedIndicator(
                    title = "DOWNLOAD",
                    value = downloadSpeed,
                    icon = Icons.Default.ArrowDownward,
                    color = DownloadGreen
                )

                SpeedIndicator(
                    title = "UPLOAD",
                    value = uploadSpeed,
                    icon = Icons.Default.ArrowUpward,
                    color = UploadRed
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = if (isConnected) {
                    formatTime(connectionSeconds)
                } else {
                    "00:00:00"
                },
                color = White,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "CONNECTION TIME",
                color = White.copy(alpha = 0.65f),
                fontSize = 11.sp,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            MenuCard(
                icon = Icons.Default.Dns,
                title = "SERVIDORES",
                subtitle = selectedServer?.name ?: "Selecionar servidor",
                iconColor = NeonBlue,
                onClick = {
                    showServerDialog = true
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            MenuCard(
                icon = Icons.Default.Settings,
                title = "CONFIGURAÇÕES",
                subtitle = "Configurações da ligação",
                iconColor = ContinentColor,
                onClick = {
                    logs = logs + "Configurações selecionadas."
                    showLogsDialog = true
                }
            )

            Spacer(modifier = Modifier.height(28.dp))

            Box(
                modifier = Modifier
                    .size(112.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                connectionColor,
                                connectionColor.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
                    .padding(8.dp)
                    .background(
                        color = connectionColor,
                        shape = CircleShape
                    )
                    .clickable {
                        if (isConnecting) return@clickable

                        if (isConnected) {
                            onDisconnect()
                            isConnected = false
                            connectionSeconds = 0
                            logs = logs + "Ligação desligada."
                        } else {
                            if (selectedServer == null) {
                                logs = logs + "Seleciona primeiro um servidor."
                                showServerDialog = true
                                return@clickable
                            }

                            isConnecting = true
                            logs = logs + "A iniciar ligação..."

                            scope.launch {
                                delay(1200)
                                onConnect()
                                isConnecting = false
                                isConnected = true
                                connectionSeconds = 0
                                logs = logs + "Pedido de ligação enviado."
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = "Ligar ou desligar",
                    tint = White,
                    modifier = Modifier.size(55.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = when {
                    isConnected -> "TAP TO DISCONNECT"
                    isConnecting -> "PLEASE WAIT..."
                    else -> "TAP TO CONNECT"
                },
                color = White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
        }

        if (showDrawer) {
            ModalNavigationDrawerContent(
                onDismiss = { showDrawer = false },
                onIp = {
                    showDrawer = false
                    scope.launch {
                        publicIp = fetchPublicIp()
                        showIpDialog = true
                    }
                },
                onUsage = {
                    dailyUsage = readDailyUsage(context)
                    showDrawer = false
                    showUsageDialog = true
                },
                onLogs = {
                    showDrawer = false
                    showLogsDialog = true
                },
                onAdmin = {
                    showDrawer = false
                    showAdminDialog = true
                },
                onAbout = {
                    showDrawer = false
                    showAboutDialog = true
                }
            )
        }

        if (showServerDialog) {
            AlertDialog(
                onDismissRequest = {
                    showServerDialog = false
                },
                containerColor = DarkBlue,
                title = {
                    Text(
                        "Selecionar servidor",
                        color = White,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    if (servers.isEmpty()) {
                        Text(
                            "Nenhum servidor disponível.",
                            color = White
                        )
                    } else {
                        Column {
                            servers.forEach { server ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedServer = server
                                            showServerDialog = false
                                        }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Dns,
                                        contentDescription = null,
                                        tint = ContinentColor
                                    )

                                    Spacer(
                                        modifier = Modifier.width(12.dp)
                                    )

                                    Text(
                                        server.name,
                                        color = White,
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (selectedServer?.id == server.id) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = ContinentColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showServerDialog = false
                        }
                    ) {
                        Text("FECHAR", color = ContinentColor)
                    }
                }
            )
        }

        if (showIpDialog) {
            InfoDialog(
                title = "Endereço IP",
                message = publicIp,
                onDismiss = { showIpDialog = false }
            )
        }

        if (showUsageDialog) {
            InfoDialog(
                title = "Consumo diário",
                message = if (dailyUsage.available) {
                    "Download: ${formatData(dailyUsage.download)}\n" +
                    "Upload: ${formatData(dailyUsage.upload)}"
                } else {
                    "Não foi possível consultar o consumo."
                },
                onDismiss = { showUsageDialog = false }
            )
        }

        if (showLogsDialog) {
            InfoDialog(
                title = "Registos",
                message = logs.joinToString("\n\n"),
                onDismiss = { showLogsDialog = false }
            )
        }

        if (showAdminDialog) {
            InfoDialog(
                title = "Sobre o Administrador",
                message = "Nome: Luka\n" +
                    "País: Moçambique\n" +
                    "WhatsApp: +258 851 854 873",
                onDismiss = { showAdminDialog = false }
            )
        }

        if (showAboutDialog) {
            InfoDialog(
                title = "Sobre o MOB Net VPN",
                message = "MOB Net VPN\n" +
                    "Aplicação Android de ligação VPN.\n\n" +
                    "Versão: 1.0.0.0\n" +
                    "Ano de criação: 2026\n\n" +
                    "© 2026 MOB Net VPN. Todos os direitos reservados.",
                onDismiss = { showAboutDialog = false }
            )
        }
    }
}
@Composable
fun Globe(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val radius = size.minDimension / 2f
            val center = Offset(
                size.width / 2f,
                size.height / 2f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF31B5FF),
                        GlobeBlue,
                        GlobeDeepBlue,
                        Color(0xFF00133F)
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            drawCircle(
                color = Color(0xFF39AFFF).copy(alpha = 0.6f),
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            val globePath = Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        left = center.x - radius,
                        top = center.y - radius,
                        right = center.x + radius,
                        bottom = center.y + radius
                    )
                )
            }

            clipPath(globePath) {
                val continent = Path().apply {
                    moveTo(center.x - radius * 0.75f, center.y - radius * 0.25f)
                    lineTo(center.x - radius * 0.55f, center.y - radius * 0.55f)
                    lineTo(center.x - radius * 0.25f, center.y - radius * 0.45f)
                    lineTo(center.x - radius * 0.12f, center.y - radius * 0.20f)
                    lineTo(center.x - radius * 0.30f, center.y + radius * 0.05f)
                    lineTo(center.x - radius * 0.45f, center.y + radius * 0.25f)
                    lineTo(center.x - radius * 0.35f, center.y + radius * 0.55f)
                    lineTo(center.x - radius * 0.58f, center.y + radius * 0.65f)
                    close()
                }

                drawPath(
                    path = continent,
                    color = ContinentColor
                )

                val secondContinent = Path().apply {
                    moveTo(center.x + radius * 0.05f, center.y - radius * 0.55f)
                    lineTo(center.x + radius * 0.35f, center.y - radius * 0.62f)
                    lineTo(center.x + radius * 0.70f, center.y - radius * 0.38f)
                    lineTo(center.x + radius * 0.55f, center.y - radius * 0.08f)
                    lineTo(center.x + radius * 0.30f, center.y + radius * 0.02f)
                    lineTo(center.x + radius * 0.15f, center.y + radius * 0.30f)
                    lineTo(center.x + radius * 0.35f, center.y + radius * 0.55f)
                    lineTo(center.x + radius * 0.12f, center.y + radius * 0.68f)
                    lineTo(center.x - radius * 0.05f, center.y + radius * 0.35f)
                    lineTo(center.x - radius * 0.02f, center.y + radius * 0.05f)
                    close()
                }

                drawPath(
                    path = secondContinent,
                    color = ContinentColor
                )

                drawOval(
                    color = Color.White.copy(alpha = 0.12f),
                    topLeft = Offset(
                        center.x - radius * 0.85f,
                        center.y - radius * 0.25f
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        radius * 1.7f,
                        radius * 0.5f
                    ),
                    style = Stroke(width = 1.dp.toPx())
                )

                drawOval(
                    color = Color.White.copy(alpha = 0.12f),
                    topLeft = Offset(
                        center.x - radius * 0.45f,
                        center.y - radius * 0.95f
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        radius * 0.9f,
                        radius * 1.9f
                    ),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun SpeedIndicator(
    title: String,
    value: String,
    icon: ImageVector,
    color: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(19.dp)
            )

            Spacer(modifier = Modifier.width(5.dp))

            Text(
                text = title,
                color = White.copy(alpha = 0.75f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = value,
            color = White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconColor: Color,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF062B70).copy(alpha = 0.85f)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 5.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(43.dp)
                    .background(
                        iconColor.copy(alpha = 0.15f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    color = White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = subtitle,
                    color = White.copy(alpha = 0.7f),
                    fontSize = 13.sp
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = White.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
fun ModalNavigationDrawerContent(
    onDismiss: () -> Unit,
    onIp: () -> Unit,
    onUsage: () -> Unit,
    onLogs: () -> Unit,
    onAdmin: () -> Unit,
    onAbout: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.78f)
                .background(DarkBlue)
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "MOB NET",
                        color = White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Text(
                        "VPN",
                        color = ContinentColor,
                        fontSize = 13.sp,
                        letterSpacing = 4.sp
                    )
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Fechar",
                        tint = White
                    )
                }
            }

            Spacer(modifier = Modifier.height(30.dp))

            DrawerOption(
                icon = Icons.Default.Public,
                title = "Endereço IP",
                onClick = onIp
            )

            DrawerOption(
                icon = Icons.Default.DataUsage,
                title = "Consumo diário",
                onClick = onUsage
            )

            DrawerOption(
                icon = Icons.Default.ReceiptLong,
                title = "Registos",
                onClick = onLogs
            )

            Spacer(modifier = Modifier.height(15.dp))

            HorizontalDivider(
                color = White.copy(alpha = 0.2f)
            )

            Spacer(modifier = Modifier.height(15.dp))

            DrawerOption(
                icon = Icons.Default.AdminPanelSettings,
                title = "Sobre o Administrador",
                onClick = onAdmin
            )

            DrawerOption(
                icon = Icons.Default.Info,
                title = "Sobre o MOB Net VPN",
                onClick = onAbout
            )

            Spacer(modifier = Modifier.weight(1f))

            Text(
                "MOB Net VPN © 2026",
                color = White.copy(alpha = 0.5f),
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        )
    }
}

@Composable
fun DrawerOption(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ContinentColor,
            modifier = Modifier.size(23.dp)
        )

        Spacer(modifier = Modifier.width(15.dp))

        Text(
            text = title,
            color = White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun InfoDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkBlue,
        title = {
            Text(
                text = title,
                color = White,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                color = White.copy(alpha = 0.85f),
                lineHeight = 22.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "FECHAR",
                    color = ContinentColor
                )
            }
        }
    )
}

private fun formatSpeed(bytesPerSecond: Long): String {
    return if (bytesPerSecond >= 1024 * 1024) {
        String.format(
            Locale.getDefault(),
            "%.2f MB/s",
            bytesPerSecond / (1024.0 * 1024.0)
        )
    } else {
        String.format(
            Locale.getDefault(),
            "%.1f KB/s",
            bytesPerSecond / 1024.0
        )
    }
}

private fun formatTime(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainingSeconds = seconds % 60

    return String.format(
        Locale.getDefault(),
        "%02d:%02d:%02d",
        hours,
        minutes,
        remainingSeconds
    )
}
