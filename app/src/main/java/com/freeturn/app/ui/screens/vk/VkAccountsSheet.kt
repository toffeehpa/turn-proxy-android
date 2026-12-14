@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.freeturn.app.ui.screens.vk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.freeturn.app.R
import com.freeturn.app.data.vk.VkAccount
import com.freeturn.app.data.vk.VkAvatars
import com.freeturn.app.ui.components.ServerRow
import com.freeturn.app.ui.components.settingsItemShape
import com.freeturn.app.ui.theme.Spacing
import java.text.DateFormat
import java.util.Date

/** Имя аккаунта в списке: имя профиля, без него - номер; пустой [id] - гость. */
@Composable
fun vkAccountName(accounts: List<VkAccount>, id: String): String {
    val index = accounts.indexOfFirst { it.id == id }
    return when {
        index < 0 -> stringResource(R.string.vk_account_guest)
        accounts[index].name.isNotBlank() -> accounts[index].name
        else -> stringResource(R.string.vk_account_item, index + 1)
    }
}

/** Аватарка из файла профиля; null - у аккаунта её нет или это гость. */
@Composable
fun rememberVkAvatar(account: VkAccount?): ImageBitmap? {
    val context = LocalContext.current
    val userId = account?.userId ?: 0L
    val avatar by produceState<ImageBitmap?>(null, userId, account?.addedAt) {
        value = if (userId == 0L) null else VkAvatars.load(context.applicationContext, userId)
    }
    return avatar
}

/**
 * Чем Relay входит в звонок: гостем (по умолчанию, аккаунты - запасные) или
 * выбранным аккаунтом. Вход в VK открывается только плюсом.
 */
@Composable
fun VkAccountsSheet(
    accounts: List<VkAccount>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onAdd: (VkAccount) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
    containerColor: Color
) {
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedId.takeIf { id -> accounts.any { it.id == id } }.orEmpty()
    val count = accounts.size + 1

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = containerColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = Spacing.sm, bottom = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.vk_accounts_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { showLogin = true }) {
                    Icon(
                        painterResource(R.drawable.add_24px),
                        contentDescription = stringResource(R.string.vk_account_add)
                    )
                }
            }
            ServerRow(
                name = stringResource(R.string.vk_account_guest),
                subtitle = null,
                isActive = selected.isEmpty(),
                shape = settingsItemShape(0, count),
                inactiveContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
                iconRes = R.drawable.person_24px,
                onClick = { onSelect("") }
            )
            accounts.forEachIndexed { index, a ->
                val isActive = a.id == selected
                ServerRow(
                    name = a.name.ifBlank { stringResource(R.string.vk_account_item, index + 1) },
                    subtitle = stringResource(R.string.vk_account_added, DateFormat.getDateInstance().format(Date(a.addedAt))),
                    isActive = isActive,
                    shape = settingsItemShape(index + 1, count),
                    inactiveContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
                    iconRes = R.drawable.person_24px,
                    image = rememberVkAvatar(a),
                    onClick = { onSelect(a.id) },
                    trailing = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { removeId = a.id }) {
                            Icon(
                                painterResource(R.drawable.delete_24px),
                                contentDescription = stringResource(R.string.vk_account_remove),
                                tint = if (isActive) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }
        }
    }

    if (showLogin) {
        VkLoginDialog(
            onLoggedIn = { showLogin = false; onAdd(it) },
            onDismiss = { showLogin = false }
        )
    }
    removeId?.let { id ->
        AlertDialog(
            onDismissRequest = { removeId = null },
            title = { Text(stringResource(R.string.vk_account_remove_title)) },
            text = { Text(stringResource(R.string.vk_account_remove_text)) },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { removeId = null; onRemove(id) }) {
                    Text(stringResource(R.string.vk_account_remove))
                }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { removeId = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}
