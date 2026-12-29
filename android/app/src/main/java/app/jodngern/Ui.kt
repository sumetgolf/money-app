package app.jodngern

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId

/* สีชุดเดียวกับเว็บแอพ */
class Pal(
    val bg: Color, val card: Color, val ink: Color, val dim: Color, val line: Color, val main: Color, val onMain: Color,
    val soft: Color, val out: Color, val income: Color, val warn: Color, val warnBg: Color,
)

private val Light = Pal(
    Color(0xFFEEF1F6), Color.White, Color(0xFF17212B), Color(0xFF5C6778), Color(0xFFDBE0EA), Color(0xFF3A3FC4), Color.White,
    Color(0xFFE4E6FA), Color(0xFFBD3A27), Color(0xFF147347), Color(0xFF8A5300), Color(0xFFFFF0D6),
)
private val Dark = Pal(
    Color(0xFF12161F), Color(0xFF1C222E), Color(0xFFEAEEF5), Color(0xFF9BA6B8), Color(0xFF2E3746), Color(0xFF8F95FF), Color(0xFF12161F),
    Color(0xFF2A2F52), Color(0xFFFF8D78), Color(0xFF5FD39B), Color(0xFFFFCA7A), Color(0xFF3B2E15),
)
val LocalPal = staticCompositionLocalOf { Light }

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.main, onPrimary = p.onMain, background = p.bg, onBackground = p.ink, surface = p.card, onSurface = p.ink,
        surfaceContainerHigh = p.card, onSurfaceVariant = p.dim, outline = p.line,
    )
    CompositionLocalProvider(LocalPal provides p) { MaterialTheme(colorScheme = scheme, content = content) }
}

@Composable
fun Txt(
    s: String, modifier: Modifier = Modifier, color: Color = LocalPal.current.ink, size: Int = 16, bold: Boolean = false,
    align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE,
) = Text(
    s, modifier, color = color, fontSize = size.sp, lineHeight = (size * 1.4).sp,
    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    textAlign = align, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
)

@Composable
fun Dim(s: String, modifier: Modifier = Modifier, align: TextAlign? = null) = Txt(s, modifier, LocalPal.current.dim, 14, align = align)

@Composable
fun H2(s: String) = Txt(s, Modifier.padding(top = 20.dp, bottom = 8.dp), bold = true)

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPal.current.card), content = content)

@Composable
fun Note(s: String, action: String? = null, onClick: () -> Unit = {}) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.warnBg).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(s, Modifier.weight(1f), p.warn, 14)
        if (action != null) TextButton(onClick) { Txt(action, color = p.warn, size = 14, bold = true) }
    }
}

enum class Kind { MAIN, SOFT, DANGER }

@Composable
fun Btn(label: String, modifier: Modifier = Modifier, kind: Kind = Kind.MAIN, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    val (bg, fg) = when (kind) {
        Kind.MAIN -> p.main to p.onMain
        Kind.SOFT -> p.soft to p.main
        Kind.DANGER -> Color.Transparent to p.out
    }
    Button(
        onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp),
        ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
    ) { Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
}

@Composable
fun Two(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }

@Composable
fun Chip(label: String, on: Boolean, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.heightIn(min = 44.dp).clip(shape)
            .background(if (!on) p.card else if (filled) p.main else p.soft)
            .border(1.dp, if (on) p.main else p.line, shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }
            .padding(horizontal = if (filled) 4.dp else 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(label, color = if (on && filled) p.onMain else p.ink, bold = on, align = TextAlign.Center) }
}

@Composable
fun TypePicker(types: List<String>, cur: String, onPick: (String) -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        types.forEach { t -> Chip(TYPE_NAMES.getValue(t), t == cur, Modifier.weight(1f), true) { onPick(t) } }
    }

@Composable
fun CatPicker(d: Data, type: String, cur: String, onPick: (String) -> Unit) {
    if (type == TRANSFER) return Dim("ย้ายเงินระหว่างบัญชีตัวเอง ไม่นับทั้งรับและจ่าย")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        d.catsFor(type).forEach { c -> Chip("${c.icon} ${c.name}", c.id == cur) { onPick(c.id) } }
    }
}

@Composable
fun Field(
    label: String, value: String, modifier: Modifier = Modifier, placeholder: String = "", number: Boolean = false,
    big: Boolean = false, warn: Boolean = false, onChange: (String) -> Unit,
) {
    val p = LocalPal.current
    Column(modifier.fillMaxWidth()) {
        Dim(label, Modifier.padding(bottom = 4.dp))
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
            placeholder = { Dim(placeholder) },
            textStyle = TextStyle(p.ink, if (big) 28.sp else 16.sp, if (big) FontWeight.SemiBold else FontWeight.Normal, textAlign = if (big) TextAlign.End else TextAlign.Start),
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = p.card, unfocusedContainerColor = p.card,
                unfocusedBorderColor = if (warn) p.warn else p.line, focusedBorderColor = if (warn) p.warn else p.main,
            ),
        )
    }
}

@Composable
fun DateField(label: String, value: String, max: String, modifier: Modifier = Modifier, warn: Boolean = false, onPick: (String) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth()) {
        Dim(label, Modifier.padding(bottom = 4.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(p.card)
                .border(if (warn) 2.dp else 1.dp, if (warn) p.warn else p.line, shape)
                .clickable(role = Role.Button) { pickDate(ctx, value, max, onPick) }.padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) { Txt(thDate(value)) }
    }
}

fun pickDate(ctx: Context, value: String, max: String, onPick: (String) -> Unit) {
    val v = LocalDate.parse(value)
    DatePickerDialog(ctx, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d).toString()) }, v.year, v.monthValue - 1, v.dayOfMonth).apply {
        datePicker.maxDate = LocalDate.parse(max).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.show()
}
