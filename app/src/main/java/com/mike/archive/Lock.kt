package com.mike.archive

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    val p = LocalPal.current
    LaunchedEffect(Unit) { onUnlock() }
    Box(Modifier.fillMaxSize().background(p.header), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(140.dp))
            Text("Archive Messages", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Application verrouillée", color = Color(0xFFC9D1E4), fontSize = 14.sp)
            Button(
                onClick = onUnlock,
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) { Text("Déverrouiller", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun LockCard(on: Boolean, onToggle: (Boolean) -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.border, shape).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Verrouiller l’app", color = p.text, fontWeight = FontWeight.SemiBold)
            Text("Empreinte, visage ou code du téléphone. Bloque aussi les captures d’écran.", color = p.muted, fontSize = 12.sp)
        }
        Switch(
            checked = on, onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent)
        )
    }
}
