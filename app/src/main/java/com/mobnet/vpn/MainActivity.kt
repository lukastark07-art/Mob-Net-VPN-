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

    var showServerDialog by remember { mutableStateOf(false) }
    var showDrawer by remember { mutableStateOf(false) }
    var showIpDialog by remember { mutableStateOf(false) }
    var showUsageDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showAdminDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    var publicIp by remember { mutableStateOf("A verificar...") }

    var dailyUsage by remember {
        mutableStateOf(DailyUsage(0, 0, false))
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
        while (true) {
            delay(1000)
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
                .padding(horizontal = 14.dp)
                .padding(top = 8.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 150.dp, max = 200.dp),
                contentAlignment = Alignment.Center
            ) {
                Globe(
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MenuCard(
                    icon = Icons.Default.LocationOn,
                    title = "SERVIDORES",
                    subtitle = selectedServer?.name ?: "Selecionar",
                    iconColor = NeonBlue,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        showServerDialog = true
                    }
                )

                MenuCard(
                    icon = Icons.Default.Settings,
                    title = "CONFIGURAÇÕES",
                    subtitle = "Configurações",
                    iconColor = ContinentColor,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        showLogsDialog = true
                    }
                )
            }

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
                                        Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = ContinentColor
                                    )

                                    Spacer(modifier = Modifier.width(12.dp))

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
                        onClick = { showServerDialog = false }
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
                message = """
                    Nome: Luka
                    País: Moçambique
                    WhatsApp: +258 851 854 873
                """.trimIndent(),
                onDismiss = { showAdminDialog = false }
            )
        }

        if (showAboutDialog) {
            InfoDialog(
                title = "Sobre o MOB Net VPN",
                message = """
                    Nome: MOB Net VPN

                    Descrição: Aplicação Android de ligação VPN.

                    Versão: 1.0.0.0

                    Ano de criação: 2026

                    © 2026 MOB Net VPN.
                    Todos os direitos reservados.
                """.trimIndent(),
                onDismiss = { showAboutDialog = false }
            )
        }
    }
}
@Composable
fun Globe(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val size = this.size.minDimension
        val radius = size / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        val globePath = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    center.x - radius,
                    center.y - radius,
                    center.x + radius,
                    center.y + radius
                )
            )
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlobeBlue,
                    NeonBlue,
                    GlobeDeepBlue,
                    DarkBlue
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )

        clipPath(globePath) {
            val continentPath = Path().apply {
                moveTo(center.x - radius * 0.72f, center.y - radius * 0.35f)
                lineTo(center.x - radius * 0.48f, center.y - radius * 0.55f)
                lineTo(center.x - radius * 0.22f, center.y - radius * 0.48f)
                lineTo(center.x - radius * 0.12f, center.y - radius * 0.25f)
                lineTo(center.x - radius * 0.32f, center.y - radius * 0.08f)
                lineTo(center.x - radius * 0.28f, center.y + radius * 0.18f)
                lineTo(center.x - radius * 0.42f, center.y + radius * 0.38f)
                lineTo(center.x - radius * 0.58f, center.y + radius * 0.12f)
                close()
            }

            drawPath(
                path = continentPath,
                color = ContinentColor
            )

            val secondContinent = Path().apply {
                moveTo(center.x + radius * 0.08f, center.y - radius * 0.58f)
                lineTo(center.x + radius * 0.48f, center.y - radius * 0.48f)
                lineTo(center.x + radius * 0.68f, center.y - radius * 0.18f)
                lineTo(center.x + radius * 0.48f, center.y + radius * 0.02f)
                lineTo(center.x + radius * 0.35f, center.y + radius * 0.32f)
                lineTo(center.x + radius * 0.12f, center.y + radius * 0.52f)
                lineTo(center.x - radius * 0.02f, center.y + radius * 0.18f)
                lineTo(center.x + radius * 0.12f, center.y - radius * 0.08f)
                close()
            }

            drawPath(
                path = secondContinent,
                color = ContinentColor
            )

            for (i in -2..2) {
                drawOval(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(
                        center.x - radius * 0.85f,
                        center.y + i * radius * 0.22f - radius * 0.12f
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        radius * 1.7f,
                        radius * 0.24f
                    ),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            drawOval(
                color = Color.White.copy(alpha = 0.18f),
                topLeft = Offset(
                    center.x - radius * 0.42f,
                    center.y - radius
                ),
                size = androidx.compose.ui.geometry.Size(
                    radius * 0.84f,
                    radius * 2f
                ),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        drawCircle(
            color = Color.White.copy(alpha = 0.35f),
            radius = radius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

@Composable
fun MenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF062B70)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 6.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconColor,
                modifier = Modifier.size(28.dp)
            )

            Spacer(modifier = Modifier.width(9.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }

            Icon(
                imageVector = Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f)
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
    ModalDrawerSheet(
        drawerContainerColor = Color(0xFF00194D),
        modifier = Modifier.fillMaxWidth(0.82f)
    ) {
        Spacer(modifier = Modifier.height(35.dp))

        Text(
            text = "MOB NET VPN",
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 22.dp)
        )

        Spacer(modifier = Modifier.height(25.dp))

        HorizontalDivider(
            color = Color.White.copy(alpha = 0.2f)
        )

        DrawerOption(
            icon = Icons.Default.Public,
            title = "Endereço IP",
            onClick = {
                onDismiss()
                onIp()
            }
        )

        DrawerOption(
            icon = Icons.Default.DataUsage,
            title = "Uso diário",
            onClick = {
                onDismiss()
                onUsage()
            }
        )

        DrawerOption(
            icon = Icons.Default.Description,
            title = "Registos",
            onClick = {
                onDismiss()
                onLogs()
            }
        )

        DrawerOption(
            icon = Icons.Default.Person,
            title = "Sobre o Administrador",
            onClick = {
                onDismiss()
                onAdmin()
            }
        )

        DrawerOption(
            icon = Icons.Default.Info,
            title = "Sobre o MOB Net VPN",
            onClick = {
                onDismiss()
                onAbout()
            }
        )

        Spacer(modifier = Modifier.weight(1f))

        HorizontalDivider(
            color = Color.White.copy(alpha = 0.2f)
        )

        Text(
            text = "Versão 1.0.0.0",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier
                .padding(22.dp)
        )
    }
}

@Composable
fun DrawerOption(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = ContinentColor
            )
        },
        label = {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp
            )
        },
        selected = false,
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(
            unselectedContainerColor = Color.Transparent,
            unselectedTextColor = Color.White
        ),
        modifier = Modifier.padding(
            horizontal = 12.dp,
            vertical = 3.dp
        )
    )
}

@Composable
fun InfoDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF062B70),
        title = {
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                color = Color.White.copy(alpha = 0.9f),
                lineHeight = 22.sp
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text(
                    text = "FECHAR",
                    color = ContinentColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
