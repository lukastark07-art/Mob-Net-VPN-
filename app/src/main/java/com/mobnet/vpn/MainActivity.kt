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
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val NavyBackground = Color(0xFF1A3A6B)
private val NavyDeep = Color(0xFF0B2350)
private val NavyLand = Color(0xFF0A1F44)
private val CardWhite = Color.White
private val TextDark = Color(0xFF1F2937)
private val DownloadGreen = Color(0xFF2E9E6A)
private val UploadPink = Color(0xFFD81B60)
private val ConnectGreen = Color(0xFF43A047)
private val PowerIdle = Color.White
private val PowerIconIdle = Color(0xFF37474F)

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
        containerColor = NavyBackground,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = NavyBackground,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                title = {
                    Text(
                        "Mob Net VPN",
                        fontWeight = FontWeight.Bold
                    )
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
                color = Color.White
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuCard(
                    icon = Icons.Default.LocationOn,
                    label = "Servidores",
                    value = "Servidor 01",
                    tint = Color(0xFFE53935),
                    onClick = {},
                    modifier = Modifier.weight(1f)
                )

                MenuCard(
                    icon = Icons.Default.Settings,
                    label = "Configurações",
                    value = "SSH Tunnel",
                    tint = Color(0xFF1E88E5),
                    onClick = {},
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Card(
                onClick = { showLogs = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = CardWhite
                ),
                elevation = CardDefaults.cardElevation(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.ReceiptLong,
                        contentDescription = "Registo",
                        tint = Color(0xFF1E88E5)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Text(
                        text = "Registo (Log)",
                        color = TextDark,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = TextDark
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            val buttonColor by animateColorAsState(
                targetValue = if (connected) ConnectGreen else PowerIdle,
                label = "powerButton"
            )

            val iconColor by animateColorAsState(
                targetValue = if (connected) Color.White
                else PowerIconIdle,
                label = "powerIcon"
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
                    tint = iconColor,
                    modifier = Modifier.size(56.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showLogs) {
        AlertDialog(
            onDismissRequest = { showLogs = false },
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
                            color = TextDark,
                            fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showLogs = false }
                ) {
                    Text("Fechar")
                }
            }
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
        colors = CardDefaults.cardColors(
            containerColor = CardWhite
        ),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = color)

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
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(76.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardWhite
        ),
        elevation = CardDefaults.cardElevation(4.dp)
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
                tint = tint,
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
                    color = Color.Gray,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = value,
                    fontSize = 14.sp,
                    color = TextDark,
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

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF2B5DA8),
                    NavyDeep
                ),
                center = Offset(
                    size.width * 0.4f,
                    size.height * 0.3f
                ),
                radius = radius * 1.8f
            ),
            radius = radius
        )

        drawOval(
            NavyLand,
            Offset(size.width * 0.18f, size.height * 0.25f),
            Size(size.width * 0.22f, size.height * 0.28f)
        )

        drawOval(
            NavyLand,
            Offset(size.width * 0.28f, size.height * 0.55f),
            Size(size.width * 0.14f, size.height * 0.28f)
        )

        drawOval(
            NavyLand,
            Offset(size.width * 0.50f, size.height * 0.22f),
            Size(size.width * 0.36f, size.height * 0.22f)
        )

        drawOval(
            NavyLand,
            Offset(size.width * 0.52f, size.height * 0.45f),
            Size(size.width * 0.20f, size.height * 0.36f)
        )
    }
}
