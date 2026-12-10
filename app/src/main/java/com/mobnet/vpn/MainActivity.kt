package com.mobnet.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// PALETA MOB NET VPN

private val DarkBlue = Color(0xFF00194D)
private val BackgroundTop = Color(0xFF00143E)
private val BackgroundMiddle = Color(0xFF00215D)
private val NeonBlue = Color(0xFF0865FF)
private val GlobeBlue = Color(0xFF168AFF)
private val GlobeDeepBlue = Color(0xFF00318D)
private val ContinentColor = Color(0xFF00DDA5)
private val DownloadGreen = Color(0xFF00DDA5)
private val UploadPink = Color(0xFFFF1680)
private val White = Color.White

class MainActivity : ComponentActivity() {

    private var vpnAuthorized = false

    private val vpnPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (result.resultCode == Activity.RESULT_OK) {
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
            MaterialTheme(colorScheme = darkColorScheme()) {
                VpnScreen(
                    onConnect = { connectVpn() },
                    onDisconnect = { disconnectVpn() }
                )
            }
        }
    }

    private fun connectVpn() {
        val permissionIntent = VpnService.prepare(this)

        if (permissionIntent != null) {
            vpnPermissionLauncher.launch(permissionIntent)
        } else {
            vpnAuthorized = true
            startVpnService()
        }
    }

    private fun startVpnService() {
        if (!vpnAuthorized) return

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    var connected by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var showLogs by remember { mutableStateOf(false) }

    val logs = remember {
        mutableStateListOf("MOB Net VPN iniciado")
    }

    LaunchedEffect(connected) {
        if (connected) {
            while (true) {
                delay(1000)
                elapsedSeconds++
            }
        }
    }

    val hours = elapsedSeconds / 3600
    val minutes = (elapsedSeconds % 3600) / 60
    val seconds = elapsedSeconds % 60

    val timer = String.format(
        "%02d:%02d:%02d",
        hours,
        minutes,
        seconds
    )

    Scaffold(
        containerColor = BackgroundTop,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = BackgroundTop,
                    titleContentColor = White,
                    navigationIconContentColor = White
                ),

                // TÍTULO + REGISTOS COM SETA
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Mob Net VPN",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1
                        )

                        TextButton(
                            onClick = {
                                showLogs = true
                            },
                            contentPadding = PaddingValues(
                                horizontal = 4.dp,
                                vertical = 0.dp
                            )
                        ) {
                            Text(
                                text = "Registos",
                                color = White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )

                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Abrir registos",
                                tint = NeonBlue,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                },

                navigationIcon = {
                    IconButton(onClick = {}) {
                        Icon(
                            Icons.Default.Menu,
                            contentDescription = "Menu"
                        )
                    }
                }
            )
        }
    ) { padding ->

        Column(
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
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SpeedCard(
                    icon = Icons.Default.ArrowDownward,
                    speed = 0,
                    color = DownloadGreen,
                    modifier = Modifier.weight(1f)
                )

                SpeedCard(
                    icon = Icons.Default.ArrowUpward,
                    speed = 0,
                    color = UploadPink,
                    modifier = Modifier.weight(1f)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Globe(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .aspectRatio(1f)
                )
            }

            Text(
                text = timer,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold,
                color = White
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuCard(
                    icon = Icons.Default.LocationOn,
                    label = "Servidores",
                    value = "Servidor 01",
                    onClick = {},
                    modifier = Modifier.weight(1f)
                )

                MenuCard(
                    icon = Icons.Default.Settings,
                    label = "Configurações",
                    value = "SSH Tunnel",
                    onClick = {},
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            val buttonColor by animateColorAsState(
                targetValue = if (connected) DownloadGreen else DarkBlue,
                label = "powerButton"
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
                        logs.add("Pedido de ligação VPN")
                    }
                },
                shape = CircleShape,
                border = BorderStroke(2.dp, NeonBlue),
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonColor
                ),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(120.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = if (connected)
                        "Desconectar" else "Conectar",
                    tint = White,
                    modifier = Modifier.size(56.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    // JANELA DE REGISTOS
    if (showLogs) {
        AlertDialog(
            onDismissRequest = {
                showLogs = false
            },
            title = {
                Text("Registo (Log)")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    logs.forEach { entry ->
                        Text(
                            text = "• $entry",
                            color = White,
                            fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogs = false
                    }
                ) {
                    Text(
                        "Fechar",
                        color = NeonBlue
                    )
                }
            },
            containerColor = DarkBlue,
            titleContentColor = White
        )
    }
}

@Composable
fun SpeedCard(
    icon: ImageVector,
    speed: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, NeonBlue),
        colors = CardDefaults.cardColors(
            containerColor = DarkBlue
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = color
            )

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = "$speed Kb/s",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

@Composable
fun MenuCard(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(76.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, NeonBlue),
        colors = CardDefaults.cardColors(
            containerColor = DarkBlue
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = NeonBlue,
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = White.copy(alpha = 0.65f),
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = value,
                    fontSize = 14.sp,
                    color = White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun Globe(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {

        val radius = size.minDimension / 2
        val center = Offset(
            size.width / 2,
            size.height / 2
        )

        // GLOBO AZUL

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlobeBlue,
                    Color(0xFF0751C9),
                    GlobeDeepBlue
                ),
                center = Offset(
                    size.width * 0.35f,
                    size.height * 0.28f
                ),
                radius = radius * 1.8f
            ),
            radius = radius,
            center = center
        )

        // LIMITA OS CONTINENTES AO INTERIOR DO GLOBO

        val globeClip = Path().apply {
            addOval(
                Rect(
                    center.x - radius,
                    center.y - radius,
                    center.x + radius,
                    center.y + radius
                )
            )
        }

        fun px(value: Float): Float {
            return center.x - radius + (radius * 2f * value)
        }

        fun py(value: Float): Float {
            return center.y - radius + (radius * 2f * value)
        }

        // FORMAS DOS CONTINENTES

        val continents = Path().apply {

            // América do Norte
            moveTo(px(0.12f), py(0.23f))
            lineTo(px(0.19f), py(0.16f))
            lineTo(px(0.28f), py(0.17f))
            lineTo(px(0.36f), py(0.25f))
            lineTo(px(0.33f), py(0.34f))
            lineTo(px(0.28f), py(0.39f))
            lineTo(px(0.24f), py(0.46f))
            lineTo(px(0.19f), py(0.40f))
            lineTo(px(0.16f), py(0.33f))
            close()

            // América Central
            moveTo(px(0.27f), py(0.43f))
            lineTo(px(0.34f), py(0.45f))
            lineTo(px(0.37f), py(0.51f))
            lineTo(px(0.33f), py(0.54f))
            close()

            // América do Sul
            moveTo(px(0.32f), py(0.50f))
            lineTo(px(0.40f), py(0.51f))
            lineTo(px(0.42f), py(0.60f))
            lineTo(px(0.39f), py(0.70f))
            lineTo(px(0.36f), py(0.83f))
            lineTo(px(0.32f), py(0.77f))
            lineTo(px(0.29f), py(0.66f))
            close()

            // Europa e Ásia
            moveTo(px(0.43f), py(0.25f))
            lineTo(px(0.49f), py(0.18f))
            lineTo(px(0.58f), py(0.17f))
            lineTo(px(0.65f), py(0.21f))
            lineTo(px(0.73f), py(0.20f))
            lineTo(px(0.84f), py(0.27f))
            lineTo(px(0.89f), py(0.35f))
            lineTo(px(0.82f), py(0.41f))
            lineTo(px(0.74f), py(0.38f))
            lineTo(px(0.67f), py(0.44f))
            lineTo(px(0.59f), py(0.39f))
            lineTo(px(0.53f), py(0.42f))
            lineTo(px(0.47f), py(0.35f))
            close()

            // África
            moveTo(px(0.47f), py(0.40f))
            lineTo(px(0.57f), py(0.40f))
            lineTo(px(0.63f), py(0.48f))
            lineTo(px(0.60f), py(0.59f))
            lineTo(px(0.56f), py(0.72f))
            lineTo(px(0.51f), py(0.68f))
            lineTo(px(0.46f), py(0.55f))
            close()

            // Austrália
            moveTo(px(0.75f), py(0.67f))
            lineTo(px(0.83f), py(0.65f))
            lineTo(px(0.88f), py(0.71f))
            lineTo(px(0.84f), py(0.78f))
            lineTo(px(0.77f), py(0.77f))
            close()
        }

        clipPath(globeClip) {
            drawPath(
                path = continents,
                color = ContinentColor
            )
        }

        // CONTORNO DO GLOBO

        drawCircle(
            color = NeonBlue,
            radius = radius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
    }
}
