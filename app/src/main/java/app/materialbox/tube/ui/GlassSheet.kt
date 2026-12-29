package app.materialbox.tube.ui

import app.materialbox.common.GlassSheetFrame
import app.materialbox.common.rememberPowerSave
import android.os.Build
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A bottom sheet of the same frosted glass as the navigation bar. Solid before Android 16 and
 * in Battery Saver.
 */
@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSheetFrame(onDismissRequest, modifier, sheetState, barTint(LocalPageLight.current), Build.VERSION.SDK_INT >= 36 && !rememberPowerSave(), content = content)
}
