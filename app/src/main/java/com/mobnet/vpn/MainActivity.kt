package com.mobnet.vpn

import android.os.Bundle
import android.net.TrafficStats
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.HttpURLConnection

private val White = Color(0xFFFFFFFF)
private val Red = Color(0xFFE51B23)
private val Blue = Color(0xFF0756B8)
private val LightBlue = Color(0xFFEAF3FF)
private val Green = Color(0xFF00B86B)
private val LightGreen = Color(0xFFE5FFF2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Red,
                    secondary = Blue,
                    background = White,
                    surface = White,
                    onPrimary = White,
                    onBackground = Blue,
                    onSurface = Blue
                )
            ) {
                VpnScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen() {
    var connected by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var showLogs by remember { mutableStateOf(false) }
    var showIP by remember { mutableStateOf(false) }
    var showUsage by remember { mutableStateOf(false) }
    var showServer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var ipAddress by remember { mutableStateOf("Toque para verificar") }
    var location by remember { mutableStateOf("") }
    var loadingIP by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf("SSH Server 01") }
    var protocol by remember { mutableStateOf("SSH Tunnel") }

    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(connected) {
        while (connected) {
            delay(1000)
            seconds++
        }
    }

    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    val timer = "%02d:%02d:%02d".format(hours, minutes, secs)

    fun checkIP() {
        scope.launch {
            loadingIP = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val connection = URL("https://ipwho.is/").openConnection()
                        as HttpURLConnection
                    connection.connectTimeout = 8000
                    connection.readTimeout = 8000
                    val response = connection.inputStream.bufferedReader().use {
                        it.readText()
                    }
                    connection.disconnect()
                    response
                }
                val ipMatch = Regex("\"ip\"\\s*:\\s*\"([^\"]+)\"").find(result)
                val cityMatch = Regex("\"city\"\\s*:\\s*\"([^\"]+)\"").find(result)
                val countryMatch = Regex("\"country\"\\s*:\\s*\"([^\"]+)\"").find(result)
                ipAddress = ipMatch?.groupValues?.get(1) ?: "Não disponível"
                location = listOfNotNull(
                    cityMatch?.groupValues?.get(1),
                    countryMatch?.groupValues?.get(1)
                ).joinToString(", ")
            } catch (e: Exception) {
                ipAddress = "Não foi possível verificar"
                location = "Verifica a ligação à internet"
            }
            loadingIP = false
        }
    }

    ModalNavigationDrawer(
        drawerState = rememberDrawerState(
            if (menuOpen) DrawerValue.Open else DrawerValue.Closed
        ),
        gesturesEnabled = true,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = White
            ) {
                Text(
                    "MOB Net VPN",
                    modifier = Modifier.padding(20.dp),
                    color = Red,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
                HorizontalDivider(color = LightBlue)
                NavigationDrawerItem(
                    label = { Text("Verificação de IP", color = Blue) },
                    selected = false,
                    onClick = {
                        menuOpen = false
                        showIP = true
                    },
                    icon = { Icon(Icons.Default.Language, null, tint = Blue) }
                )
                NavigationDrawerItem(
                    label = { Text("Consumo diário", color = Blue) },
                    selected = false,
                    onClick = {
                        menuOpen = false
                        showUsage = true
                    },
                    icon = { Icon(Icons.Default.DataUsage, null, tint = Blue) }
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(White)
        ) {
            // CABEÇALHO VERMELHO
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Red)
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.Menu, null, tint = White)
                    }
                    Text(
                        "MOB Net VPN",
                        color = White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    "Registos  ›",
                    color = White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        showLogs = true
                    }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(16.dp))

                // VELOCIDADES
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SpeedIndicator("DOWNLOAD", "0.00 KB/s", Green, Icons.Default.Download)
                    SpeedIndicator("UPLOAD", "0.00 KB/s", Red, Icons.Default.Upload)
                }

                Spacer(Modifier.height(16.dp))

                // TEMPORIZADOR
                Text(
                    "TEMPO DE LIGAÇÃO",
                    color = Blue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    timer,
                    color = Blue,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(10.dp))

                // GLOBO
                Globe(
                    modifier = Modifier
                        .size(205.dp)
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    if (connected) "Ligado" else "Desligado",
                    color = if (connected) Green else Red,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(12.dp))

                // BOTÃO DE LIGAÇÃO
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Green)
                        .clickable {
                            connected = !connected
                            if (!connected) seconds = 0
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.PowerSettingsNew,
                        contentDescription = "Ligar ou desligar",
                        tint = White,
                        modifier = Modifier.size(39.dp)
                    )
                }

                Spacer(Modifier.height(20.dp))

                // SERVIDOR E CONFIGURAÇÕES
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    InfoCard(
                        title = "SERVIDOR",
                        value = server,
                        icon = Icons.Default.LocationOn,
                        modifier = Modifier.weight(1f),
                        onClick = { showServer = true }
                    )
                    InfoCard(
                        title = "CONFIGURAÇÕES",
                        value = protocol,
                        icon = Icons.Default.Settings,
                        modifier = Modifier.weight(1f),
                        onClick = { showSettings = true }
                    )
                }
            }
        }
    }

    if (showLogs) {
        SimpleDialog("Registos", "Ainda não existem registos de ligação.") {
            showLogs = false
        }
    }

    if (showIP) {
        AlertDialog(
            onDismissRequest = { showIP = false },
            containerColor = White,
            title = { Text("Verificação de IP", color = Red) },
            text = {
                Column {
                    Text("Endereço IP:", color = Blue)
                    Text(ipAddress, color = Blue, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(location, color = Blue)
                    if (loadingIP) {
                        CircularProgressIndicator(color = Red)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { checkIP() }) {
                    Text("Verificar", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showIP = false }) {
                    Text("Fechar", color = Blue)
                }
            }
        )
    }

    if (showUsage) {
        val rx = TrafficStats.getUidRxBytes(Process.myUid())
        val tx = TrafficStats.getUidTxBytes(Process.myUid())
        AlertDialog(
            onDismissRequest = { showUsage = false },
            containerColor = White,
            title = { Text("Consumo diário", color = Red) },
            text = {
                Column {
                    Text("Download: ${dataSize(rx)}", color = Green)
                    Text("Upload: ${dataSize(tx)}", color = Red)
                    Text("Total: ${dataSize(rx + tx)}", color = Blue)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Valores de tráfego contabilizados para a aplicação desde que o Android iniciou os contadores.",
                        color = Blue,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showUsage = false }) {
                    Text("Fechar", color = Red)
                }
            }
        )
    }

    if (showServer) {
        AlertDialog(
            onDismissRequest = { showServer = false },
            containerColor = White,
            title = { Text("Selecionar servidor", color = Red) },
            text = {
                Column {
                    listOf("SSH Server 01", "SSH Server 02", "SSH Server 03").forEach {
                        Text(
                            it,
                            color = Blue,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    server = it
                                    showServer = false
                                }
                                .padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showServer = false }) {
                    Text("Fechar", color = Red)
                }
            }
        )
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = White,
            title = { Text("Protocolo", color = Red) },
            text = {
                Column {
                    listOf("SSH Tunnel", "V2Ray", "UDP").forEach {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    protocol = it
                                    showSettings = false
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = protocol == it,
                                onClick = {
                                    protocol = it
                                    showSettings = false
                                },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = Red,
                                    unselectedColor = Blue
                                )
                            )
                            Text(it, color = Blue)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Fechar", color = Red)
                }
            }
        )
    }
}

@Composable
fun SpeedIndicator(
    title: String,
    value: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(5.dp))
            Text(title, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(value, color = Blue, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun InfoCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(LightBlue)
            .border(1.dp, Blue.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Red, modifier = Modifier.size(25.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Blue, fontSize = 12.sp)
    }
}

@Composable
fun Globe(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2
        val center = Offset(size.width / 2, size.height / 2)

        drawCircle(
            color = Blue,
            radius = radius,
            center = center
        )

        drawCircle(
            color = Color(0xFF168AFF),
            radius = radius * 0.83f,
            center = center
        )

        // Continentes estilizados
        val green = Color(0xFF00DDA5)

        drawOval(
            color = green,
            topLeft = Offset(center.x - radius * 0.65f, center.y - radius * 0.45f),
            size = androidx.compose.ui.geometry.Size(radius * 0.65f, radius * 0.45f)
        )
        drawOval(
            color = green,
            topLeft = Offset(center.x - radius * 0.12f, center.y - radius * 0.05f),
            size = androidx.compose.ui.geometry.Size(radius * 0.35f, radius * 0.85f)
        )
        drawOval(
            color = green,
            topLeft = Offset(center.x + radius * 0.20f, center.y - radius * 0.55f),
            size = androidx.compose.ui.geometry.Size(radius * 0.55f, radius * 0.35f)
        )

        drawCircle(
            color = White.copy(alpha = 0.35f),
            radius = radius,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
        )
    }
}

@Composable
fun SimpleDialog(
    title: String,
    message: String,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = White,
        title = { Text(title, color = Red) },
        text = { Text(message, color = Blue) },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text("Fechar", color = Red)
            }
        }
    )
}

fun dataSize(bytes: Long): String {
    if (bytes < 0) return "Indisponível"
    return if (bytes >= 1024L * 1024L * 1024L) {
        "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    } else {
        "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }
}
