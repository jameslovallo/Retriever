package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.model.RcloneProvider

@DrawableRes
fun providerIconResource(providerId: String): Int? = when (providerId.lowercase()) {
    "box" -> R.drawable.ic_provider_box
    "dropbox" -> R.drawable.ic_provider_dropbox
    "iclouddrive" -> R.drawable.ic_provider_icloud
    "google cloud storage" -> R.drawable.ic_provider_google_cloud
    "drive" -> R.drawable.ic_provider_google_drive
    "azureblob", "azurefiles" -> R.drawable.ic_provider_azure
    "onedrive" -> R.drawable.ic_provider_onedrive
    "pcloud" -> R.drawable.ic_provider_pcloud
    "mega" -> R.drawable.ic_provider_mega
    "protondrive" -> R.drawable.ic_provider_proton_drive
    "google photos" -> R.drawable.ic_provider_google_photos
    "koofr" -> R.drawable.ic_provider_koofr
    "yandex" -> R.drawable.ic_provider_yandex_disk
    "jottacloud" -> R.drawable.ic_provider_jottacloud
    "mailru" -> R.drawable.ic_provider_mailru
    "pikpak" -> R.drawable.ic_provider_pikpak
    "linkbox" -> R.drawable.ic_provider_linkbox
    "oracleobjectstorage" -> R.drawable.ic_provider_oracle_cloud
    "webdav" -> R.drawable.ic_provider_nextcloud
    else -> null
}

@Composable
fun ProviderIcon(
    provider: RcloneProvider,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val iconResource = providerIconResource(provider.id)
    if (iconResource == null) {
        Icon(
            imageVector = Icons.Rounded.CloudQueue,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier
        )
    } else {
        Icon(
            painter = painterResource(iconResource),
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier
        )
    }
}
