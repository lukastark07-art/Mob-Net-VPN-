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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
                onError(
                    "Erro ao carregar servidores: ${error.localizedMessage}"
                )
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

// ----------------------------------------------------
// ECRÃ PRINCIPAL
// ----------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var connected by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }

    var selectedServer by remember {
        mutableStateOf<ServerConfig?>(null)
    }

    var selectedProtocol by remember {
        mutableStateOf("SSH Tunnel")
    }

    var showServer by remember { mutableStateOf(false) }
    var showProtocol by remember { mutableStateOf(false) }
    var showIP by remember { mutableStateOf(false) }
    var showUsage by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(
        initialValue = DrawerValue.Closed
    )

    var servers by remember {
        mutableStateOf<List<ServerConfig>>(emptyList())
    }

    var publicIP by remember {
        mutableStateOf("A verificar...")
    }

    var downloadSpeed by remember {
        mutableStateOf("0 MB")
    }

    var uploadSpeed by remember {
        mutableStateOf("0 MB")
    }

    var connectionTime by remember {
        mutableLongStateOf(0L)
    }

    var logs by remember {
        mutableStateOf(listOf("MOB Net VPN iniciado"))
    }

    var dailyUsage by remember {
        mutableStateOf(readDailyUsage(context))
    }

    DisposableEffect(Unit) {
        val registration = listenToServers(
            onUpdate = { result ->
                servers = result

                if (selectedServer == null && result.isNotEmpty()) {
                    selectedServer = result.first()
                }
            },
            onError = { message ->
                Toast.makeText(
                    context,
                    message,
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        onDispose {
            registration.remove()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            publicIP = fetchPublicIp()
            delay(30000)
        }
    }

    LaunchedEffect(connected) {
        if (connected) {
            while (connected) {
                delay(1000)
                connectionTime++
            }
        } else {
            connectionTime = 0
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val received = TrafficStats.getUidRxBytes(Process.myUid())
            val sent = TrafficStats.getUidTxBytes(Process.myUid())

            downloadSpeed = formatData(received.coerceAtLeast(0))
            uploadSpeed = formatData(sent.coerceAtLeast(0))
            dailyUsage = readDailyUsage(context)

            delay(1000)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = DarkBlue
            ) {
                Text(
                    text = "MOB Net VPN",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = White,
                    modifier = Modifier.padding(20.dp)
                )

                HorizontalDivider(color = NeonBlue)

                DrawerOption(
                    title = "Endereço IP",
                    icon = Icons.Default.Language,
                    color = White
                ) {
                    scope.launch {
                        drawerState.close()
                        showIP = true
                    }
                }

                DrawerOption(
                    title = "Consumo diário",
                    icon = Icons.Default.DataUsage,
                    color = White
                ) {
                    scope.launch {
                        drawerState.close()
                        showUsage = true
                    }
                }

                DrawerOption(
                    title = "Registos",
                    icon = Icons.Default.List,
                    color = White
                ) {
                    scope.launch {
                        drawerState.close()
                        showLogs = true
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = BackgroundTop
        ) { padding ->

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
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
                val screenHeight = maxHeight

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Cabeçalho original
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch { drawerState.open() }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Menu",
                                tint = White
                            )
                        }
                        Text(
                            text = "Mob Net VPN",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = White
                        )
                    }

                    Spacer(modifier = Modifier.height(48.dp))

                    // Velocidades acima do globo
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpeedIndicator(
                            value = downloadSpeed,
                            color = DownloadGreen,
                            icon = Icons.Default.ArrowDownward
                        )
                        SpeedIndicator(
                            value = uploadSpeed,
                            color = UploadRed,
                            icon = Icons.Default.ArrowUpward
                        )
                    }

                    Spacer(modifier = Modifier.height(48.dp))

                    Globe(
                        modifier = Modifier.size(
                            (screenHeight * 0.30f).coerceAtMost(310.dp)
                        )
                    )

                    Spacer(modifier = Modifier.height(42.dp))

                    Text(
                        text = String.format(
                            Locale.getDefault(),
                            "%02d:%02d:%02d",
                            connectionTime / 3600,
                            (connectionTime % 3600) / 60,
                            connectionTime % 60
                        ),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = White
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = when {
                            connected -> "Conectado"
                            connecting -> "A conectar..."
                            else -> "Desligado"
                        },
                        fontSize = 16.sp,
                        color = if (connected) DownloadGreen else White.copy(alpha = 0.7f)
                    )

                    Spacer(modifier = Modifier.height(56.dp))

                    // Cartões lado a lado, como na interface aprovada
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        MenuCard(
                            icon = Icons.Default.LocationOn,
                            label = "Servidores",
                            value = selectedServer?.name ?: "SSH Server 01",
                            iconColor = UploadRed,
                            cardHeight = 112.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { showServer = true }
                        )
                        MenuCard(
                            icon = Icons.Default.Settings,
                            label = "Configurações",
                            value = selectedProtocol,
                            iconColor = NeonBlue,
                            cardHeight = 112.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { showProtocol = true }
                        )
                    }

                    Spacer(modifier = Modifier.height(52.dp))

                    // Botão circular com contorno azul, sem fundo vermelho/verde
                    Box(
                        modifier = Modifier
                            .size(150.dp)
                            .border(3.dp, NeonBlue, CircleShape)
                            .background(Color.Transparent, CircleShape)
                            .then(
                                Modifier.clickable {
                                    if (!connected && !connecting) {
                                        connecting = true
                                        logs = logs + "Pedido de ligação enviado"
                                        onConnect()
                                        connected = true
                                        connecting = false
                                    } else {
                                        onDisconnect()
                                        connected = false
                                        connecting = false
                                        logs = logs + "Pedido para desligar enviado"
                                    }
                                }
                            )
                            .padding(5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(DarkBlue.copy(alpha = 0.35f), CircleShape)
                                .then(
                                    Modifier
                                        .padding(0.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PowerSettingsNew,
                                contentDescription = "Ligar ou desligar",
                                tint = White,
                                modifier = Modifier.size(68.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(30.dp))
                }
                }
            }
        }
    }

    if (showServer) {
        AlertDialog(
            onDismissRequest = {
                showServer = false
            },
            containerColor = DarkBlue,
            title = {
                Text(
                    "Selecionar servidor",
                    color = White
                )
            },
            text = {
                if (servers.isEmpty()) {
                    Text(
                        "Nenhum servidor disponível.",
                        color = White
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 350.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        servers.forEach { server ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedServer = server
                                        selectedProtocol = server.protocol
                                        showServer = false
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        server.name,
                                        color = White,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        "${server.host}:${server.port}",
                                        color = DownloadGreen,
                                        fontSize = 12.sp
                                    )

                                    Text(
                                        server.protocol,
                                        color = White,
                                        fontSize = 12.sp
                                    )
                                }

                                if (selectedServer?.id == server.id) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Selecionado",
                                        tint = DownloadGreen
                                    )
                                }
                            }

                            HorizontalDivider(
                                color = NeonBlue.copy(alpha = 0.3f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showServer = false }
                ) {
                    Text("Fechar", color = DownloadGreen)
                }
            }
        )
    }

    if (showProtocol) {
        SelectionDialog(
            title = "Selecionar protocolo",
            options = listOf(
                "SSH Tunnel",
                "V2Ray VMess",
                "UDP"
            ),
            selected = selectedProtocol,
            onSelect = { protocol ->
                selectedProtocol = protocol
                showProtocol = false
            },
            onDismiss = {
                showProtocol = false
            }
        )
    }

    if (showIP) {
        AlertDialog(
            onDismissRequest = {
                showIP = false
            },
            containerColor = DarkBlue,
            title = {
                Text("Endereço IP", color = White)
            },
            text = {
                Text(
                    publicIP,
                    color = White
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showIP = false }
                ) {
                    Text("Fechar", color = DownloadGreen)
                }
            }
        )
    }

    if (showUsage) {
        AlertDialog(
            onDismissRequest = {
                showUsage = false
            },
            containerColor = DarkBlue,
            title = {
                Text("Consumo diário", color = White)
            },
            text = {
                Column {
                    if (dailyUsage.available) {
                        Text(
                            "Dados recebidos: ${formatData(dailyUsage.download)}",
                            color = White
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            "Dados enviados: ${formatData(dailyUsage.upload)}",
                            color = White
                        )
                    } else {
                        Text(
                            "Estatísticas de tráfego indisponíveis neste dispositivo.",
                            color = White
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showUsage = false }
                ) {
                    Text("Fechar", color = DownloadGreen)
                }
            }
        )
    }

    if (showLogs) {
        AlertDialog(
            onDismissRequest = {
                showLogs = false
            },
            containerColor = DarkBlue,
            title = {
                Text("Registos", color = White)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    logs.forEach { log ->
                        Text(
                            text = "• $log",
                            color = White,
                            modifier = Modifier.padding(vertical = 4.dp),
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showLogs = false }
                ) {
                    Text("Fechar", color = DownloadGreen)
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
    cardHeight: Dp,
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

        val globeRect = Rect(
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
