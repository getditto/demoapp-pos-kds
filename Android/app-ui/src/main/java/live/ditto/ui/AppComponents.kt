package live.ditto.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp

@Composable
fun AppIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier, description: String? = null, size: Dp = AppLayout.iconSize) {
    Icon(painterResource(icon), contentDescription = description, modifier = modifier.size(size))
}

@Composable
fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, secondary: Boolean = false) {
    if (secondary) {
        OutlinedButton(
            onClick,
            modifier.heightIn(min = AppLayout.controlHeight),
            enabled = enabled,
            shape = CircleShape,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            border = BorderStroke(AppLayout.borderWidth, MaterialTheme.colorScheme.outlineVariant)
        ) { Text(text, style = AppTypography.action, textAlign = TextAlign.Center) }
    } else {
        Button(
            onClick,
            modifier.heightIn(min = AppLayout.controlHeight),
            enabled = enabled,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.actionFill, contentColor = AppColors.onAction)
        ) { Text(text, style = AppTypography.action, textAlign = TextAlign.Center) }
    }
}

@Composable
fun AppTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, destructive: Boolean = false) {
    TextButton(
        onClick,
        modifier.heightIn(min = AppLayout.controlHeight),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    ) { Text(text, style = AppTypography.action, textAlign = TextAlign.Center) }
}

enum class AppSurfaceStyle { STANDARD, OUTLINED, COMPACT }

private val AppSurfaceStyle.cornerRadius: Dp
    get() = if (this == AppSurfaceStyle.COMPACT) AppLayout.buttonRadius else AppLayout.radius

@Composable
fun AppSurface(modifier: Modifier = Modifier, style: AppSurfaceStyle = AppSurfaceStyle.STANDARD, contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(AppLayout.padding), content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier,
        shape = RoundedCornerShape(style.cornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = if (style == AppSurfaceStyle.OUTLINED) BorderStroke(AppLayout.borderWidth, AppColors.subtleBorder) else null
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun AppRow(title: String, @DrawableRes icon: Int? = null, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null, eyebrow: String? = null, outlined: Boolean = false, enabled: Boolean = true, trailing: @Composable RowScope.() -> Unit = { AppIcon(R.drawable.phosphor_caret_right) }) {
    Surface(
        onClick,
        modifier.fillMaxWidth(),
        enabled = enabled,
        shape = RoundedCornerShape(AppLayout.radius),
        color = MaterialTheme.colorScheme.surface,
        border = if (outlined) BorderStroke(AppLayout.borderWidth, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Row(Modifier.padding(AppLayout.padding).heightIn(min = AppRowLayout(eyebrow).minimumHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
            icon?.let { AppIcon(it) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppLayout.smallGap)) {
                eyebrow?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(title, style = MaterialTheme.typography.bodyLarge)
                detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            trailing()
        }
    }
}

@Composable
fun AppField(label: String, modifier: Modifier = Modifier, error: String? = null, content: @Composable () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(hasFocus, keyboardHeight) {
        if (hasFocus) requester.bringIntoView()
    }
    Column(modifier.bringIntoViewRequester(requester).onFocusChanged { hasFocus = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Box(
            Modifier.fillMaxWidth().border(AppLayout.borderWidth, if (error == null) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.error, RoundedCornerShape(AppLayout.buttonRadius))
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(AppLayout.buttonRadius))
                .heightIn(min = AppLayout.controlHeight).padding(AppLayout.mediumGap),
            contentAlignment = Alignment.CenterStart
        ) { content() }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
fun AppTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    onDone: () -> Unit = {},
    enabled: Boolean = true
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = keyboardOptions,
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() })
    )
}

@Composable
fun AppChoiceRow(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(AppLayout.smallRadius))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = AppLayout.mediumGap, vertical = AppLayout.gap).heightIn(min = AppLayout.compactRowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun AppHeader(title: String, modifier: Modifier = Modifier, expanded: Boolean = false, backAction: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val layout = AppHeaderLayout(expanded)
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = layout.horizontalPadding, vertical = layout.verticalPadding)) {
        Row(Modifier.fillMaxWidth().heightIn(min = layout.height), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
            Icon(painterResource(R.drawable.ditto_symbol), "Ditto", Modifier.size(layout.symbolWidth, layout.symbolHeight))
            if (layout.expanded) Text(title, style = AppTypography.pageTitle)
            trailing()
        }
        if (!layout.expanded) {
            Row(Modifier.heightIn(min = AppLayout.pageTitleHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
                if (backAction != null) {
                    androidx.compose.material3.IconButton(onClick = backAction) { AppIcon(R.drawable.phosphor_arrow_left, description = "Back") }
                }
                Text(title, style = AppTypography.pageTitle)
            }
        }
    }
}

@Composable
fun AppEmptyState(title: String, message: String, @DrawableRes icon: Int, modifier: Modifier = Modifier, style: AppEmptyStateStyle = AppEmptyStateStyle.STANDARD) {
    Box(modifier.fillMaxSize().padding(AppLayout.sectionGap), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(style.spacing)) {
            CompositionLocalProvider(LocalContentColor provides style.iconColor) {
                AppIcon(icon, size = style.iconSize)
            }
            Text(title, style = style.titleStyle, textAlign = TextAlign.Center)
            Text(message, style = style.messageStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun AppWell(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier.heightIn(min = AppLayout.wellHeight),
        shape = RoundedCornerShape(AppLayout.radius),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(AppLayout.borderWidth, AppColors.subtleBorder)
    ) { Box(Modifier.fillMaxWidth().padding(AppLayout.sectionGap), contentAlignment = Alignment.Center) { content() } }
}
