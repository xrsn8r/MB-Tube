package app.materialbox.tube.ui

import androidx.compose.ui.semantics.selected
import androidx.compose.material3.SwitchDefaults
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The one thing to do on a page: a white pill, dark on a light page. */
@Composable
internal fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, height: Dp = 48.dp) = Button(
    onClick, ButtonDefaults.shapes(CircleShape, RoundedCornerShape(16.dp)), modifier.heightIn(min = height), enabled,
    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.surface),
    contentPadding = PaddingValues(start = if (icon != null) 18.dp else 24.dp, end = 24.dp),
) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(24.dp))
    Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
}

/** What comes second: a veil over the page. */
@Composable
internal fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, height: Dp = 48.dp) = Button(
    onClick, ButtonDefaults.shapes(CircleShape, RoundedCornerShape(16.dp)), modifier.heightIn(min = height), enabled,
    colors = ButtonDefaults.buttonColors(veil(), MaterialTheme.colorScheme.onSurface, veil(0.06f), MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)),
    contentPadding = PaddingValues(start = if (icon != null) 16.dp else 20.dp, end = 20.dp),
) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(20.dp))
    Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

/** A round button, a veil over the page. White when it's [on]. [over] a picture it's darker, so it can be seen on any. */
@Composable
internal fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean = false, size: Dp = 48.dp, over: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (over) Color.Black.copy(alpha = 0.45f) else if (on) c.onSurface else veil(), label = "fill")
    val ink by animateColorAsState(if (over) Color.White else if (on) c.surface else c.onSurface, label = "ink")
    Box(modifier.size(size).clip(CircleShape).background(fill).clickable(role = Role.Button, onClick = onClick), Alignment.Center) { Icon(icon, label, Modifier.size(24.dp), ink) }
}

/** One of a few to choose from: white when it's the one. */
@Composable
internal fun Pick(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (on) c.onSurface else veil(0.1f), label = "fill"); val ink by animateColorAsState(if (on) c.surface else c.onSurface, label = "ink")
    Box(
        modifier.heightIn(min = 40.dp).clip(CircleShape).background(fill).clickable(role = Role.Tab, onClick = onClick).semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 16.dp),
        Alignment.Center,
    ) { Text(label, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

/** A row of choices, one of which is on. */
@Composable
internal fun Picks(labels: List<String>, on: Int, onPick: (Int) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
    labels.forEachIndexed { n, label -> Pick(label, n == on, { onPick(n) }) }
}

/** The name of a part of a page, with something small at its end. */
@Composable
internal fun PartTitle(text: String, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null) = Row(modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 8.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge); end?.invoke()
}

@Composable
internal fun Small(text: String, modifier: Modifier = Modifier) = Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** A word that does something, at the end of a [PartTitle]. */
@Composable
internal fun SmallLink(text: String, onClick: () -> Unit) = Text(text, Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp), glowColour(), style = MaterialTheme.typography.labelLarge)

/** The top of a page: its name, the way back, and buttons. */
@Composable
internal fun PageHead(title: String, onBack: (() -> Unit)? = null, /** Whether the name shows. */ named: Boolean = true, over: Boolean = false, buttons: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 8.dp, bottom = 6.dp).heightIn(min = 52.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    if (onBack != null) RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, over = over)
    Box(Modifier.weight(1f)) { if (named) Text(title, style = if (onBack != null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    buttons()
}

/** Something is on its way. */
@Composable
internal fun Spinner(modifier: Modifier = Modifier) = LoadingIndicator(modifier, glowColour())

/** A switch in the page's colour. */
@Composable
internal fun Toggle(on: Boolean, onChange: ((Boolean) -> Unit)? = null, modifier: Modifier = Modifier) = Switch(on, onChange, modifier, colors = SwitchDefaults.colors(
    checkedTrackColor = glowColour(), checkedThumbColor = if (LocalDarkTheme.current) Color.Black else Color.White,
    uncheckedTrackColor = veil(0.1f), uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant, uncheckedBorderColor = veil(0.3f),
))
