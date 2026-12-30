package com.nethrlink.app.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

internal fun generateQrImageBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        val fg = AndroidColor.WHITE
        val bg = AndroidColor.TRANSPARENT
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) fg else bg
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        bmp.asImageBitmap()
    }.getOrNull()
}

@Composable
fun ReleasesQrCard(
    modifier: Modifier = Modifier,
    qrSize: Dp = 176.dp,
    title: String = "Get NethrLink for PC",
    subtitle: String = "Scan this QR code or open the link on your Windows or Linux PC to download NethrLink."
) {
    val qrBitmap = remember { generateQrImageBitmap(NethrLinks.GITHUB_RELEASES_URL, 512) }
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    var copied by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = androidx.compose.foundation.BorderStroke(1.dp, NethrColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LaptopMac,
                    contentDescription = null,
                    tint = NethrColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            if (qrBitmap != null) {
                NetherPortalBackdrop(
                    activeGlow = true,
                    modifier = Modifier
                        .size(qrSize)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, NethrColors.PortalGlow, RoundedCornerShape(12.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0x880C041C))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "QR code for NethrLink GitHub Releases",
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(qrSize - 16.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = NethrColors.CanvasBg,
                border = androidx.compose.foundation.BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = NethrLinks.GITHUB_RELEASES_DISPLAY,
                    style = MaterialTheme.typography.labelMedium,
                    color = NethrColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(NethrLinks.GITHUB_RELEASES_URL))
                        copied = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (copied) "Copied!" else "Copy Link", fontWeight = FontWeight.Medium)
                }
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(NethrLinks.GITHUB_RELEASES_URL) } },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Releases", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun DesktopDownloadQrDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NethrColors.Surface1,
        titleContentColor = NethrColors.TextPrimary,
        textContentColor = NethrColors.TextSecondary,
        title = {
            Text("Install NethrLink Desktop", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            ReleasesQrCard(qrSize = 184.dp)
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = NethrColors.AccentPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
