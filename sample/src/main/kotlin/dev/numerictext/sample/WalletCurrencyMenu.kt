@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.numerictext.sample

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.SplitButtonShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Stable
internal class WalletCurrencyMenuState {
    var expanded by mutableStateOf(false)
    var anchor by mutableStateOf<LayoutCoordinates?>(null)
    val triggerFocus = FocusRequester()
}

@Composable
internal fun WalletCurrencySplitButton(wallet: PaymentWallet, menu: WalletCurrencyMenuState) {
    val interaction = remember { MutableInteractionSource() }
    val chevron = painterResource(R.drawable.ic_calculator_chevron)
    val colors = ButtonDefaults.buttonColors(containerColor = WalletGreen, contentColor = Color.White)
    val trailingShapes = SplitButtonDefaults.trailingButtonShapesFor(40.dp)
    // Both the native shape and the arrow target the open state from touch down.
    val continuousShapes = remember(trailingShapes) {
        SplitButtonShapes(trailingShapes.shape, trailingShapes.checkedShape, trailingShapes.checkedShape)
    }
    SplitButtonLayout(
        modifier = Modifier.onGloballyPositioned { menu.anchor = it },
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = { menu.expanded = !menu.expanded },
                modifier = Modifier.size(55.dp, 40.dp),
                colors = colors,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(wallet.name, fontFamily = walletTextFont, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = menu.expanded,
                onCheckedChange = { menu.expanded = it },
                modifier = Modifier.size(48.dp, 40.dp).focusRequester(menu.triggerFocus),
                shapes = continuousShapes,
                colors = colors.copy(containerColor = if (menu.expanded) WalletAccentInk else WalletGreen),
                contentPadding = PaddingValues(0.dp),
                interactionSource = interaction,
            ) {
                val pressed by interaction.collectIsPressedAsState()
                val turn = animateFloatAsState(
                    if (pressed || menu.expanded) 1f else 0f,
                    MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "Currency chevron",
                )
                Icon(chevron, "Choose currency", Modifier.size(20.dp).graphicsLayer { rotationZ = 180f * turn.value })
            }
        },
    )
}

@Composable
internal fun WalletCurrencyOverlay(
    menu: WalletCurrencyMenuState,
    host: LayoutCoordinates?,
    wallet: PaymentWallet,
    onSelect: (PaymentWallet) -> Unit,
    modifier: Modifier,
) {
    val focus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val close = {
        menu.expanded = false
        if (inputMode.inputMode == InputMode.Keyboard) menu.triggerFocus.requestFocus()
        Unit
    }
    BackHandler(enabled = menu.expanded, onBack = close)
    LaunchedEffect(menu.expanded) {
        if (menu.expanded && inputMode.inputMode == InputMode.Keyboard) focus.requestFocus()
    }

    val visibility = animateFloatAsState(
        if (menu.expanded) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "Currency menu",
    )
    val placeMenu by remember { derivedStateOf { menu.expanded || visibility.value > 0f } }
    val check = painterResource(R.drawable.ic_wallet_check)

    Box(modifier) {
        if (menu.expanded) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
        }

        // Keep the native menu measured in the Wallet window. Opening only places and reveals it.
        Layout(
            modifier = Modifier.matchParentSize(),
            content = {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes(),
                    containerColor = WalletSurface,
                    modifier = Modifier.width(120.dp).semantics { paneTitle = "Currency" }.graphicsLayer {
                        val progress = visibility.value.coerceIn(0f, 1f)
                        alpha = progress
                        scaleX = .94f + .06f * progress
                        scaleY = scaleX
                        transformOrigin = TransformOrigin(1f, 0f)
                    },
                ) {
                    PaymentWallet.entries.forEachIndexed { index, option ->
                        DropdownMenuItem(
                            text = { Text(option.name, fontFamily = walletTextFont) },
                            shape = MenuDefaults.itemShape(index, PaymentWallet.entries.size).shape,
                            modifier = Modifier
                                .then(if (option == wallet) Modifier.focusRequester(focus) else Modifier)
                                .focusProperties { canFocus = menu.expanded },
                            onClick = {
                                if (menu.expanded) {
                                    close()
                                    onSelect(option)
                                }
                            },
                            trailingIcon = if (option == wallet) {
                                { Icon(check, "Selected", Modifier.size(18.dp)) }
                            } else null,
                        )
                    }
                }
            },
        ) { measurables, constraints ->
            val panel = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
            val gap = 4.dp.roundToPx()
            layout(constraints.maxWidth, constraints.maxHeight) {
                val anchor = menu.anchor
                if (placeMenu && host?.isAttached == true && anchor?.isAttached == true) {
                    val origin = host.localPositionOf(anchor, Offset.Zero)
                    val x = (origin.x.roundToInt() + anchor.size.width - panel.width).coerceIn(0, constraints.maxWidth - panel.width)
                    val below = origin.y.roundToInt() + anchor.size.height + gap
                    val above = origin.y.roundToInt() - panel.height - gap
                    val y = if (below + panel.height <= constraints.maxHeight) below else above
                    panel.place(x, y.coerceIn(0, constraints.maxHeight - panel.height))
                }
            }
        }
    }
}
