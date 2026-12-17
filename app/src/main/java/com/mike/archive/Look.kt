package com.mike.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun hueOf(c: Color): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    return hsv[0]
}

fun lookFromHue(h: Float): Look = Look(
    Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 0.80f, 0.95f))),
    Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 0.60f, 0.25f)))
)

@Composable
fun ColorCard(look: Look, setLook: (Look) -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(14.dp)
    var hue by remember { mutableFloatStateOf(hueOf(look.accent)) }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Couleur de l’app", color = p.text, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Presets.forEach { (name, l) ->
                val on = l == look
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(l.accent)
                        .border(if (on) 3.dp else 1.dp, if (on) p.text else p.border, CircleShape)
                        .semantics { contentDescription = name }
                        .clickable { setLook(l); hue = hueOf(l.accent) }
                )
            }
        }
        Text("Couleur personnalisée", color = p.muted, fontSize = 12.sp)
        Slider(
            value = hue,
            onValueChange = { hue = it; setLook(lookFromHue(it)) },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent)
        )
    }
}
