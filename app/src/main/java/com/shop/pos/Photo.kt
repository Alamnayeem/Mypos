package com.shop.pos

import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File

@Composable fun Photo(path: String) {
    val bitmap = remember(path) { if (path.isBlank()) null else BitmapFactory.decodeFile(path) }
    if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.size(72.dp))
}

@Composable fun PhotoButton(picked: (String) -> Unit) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) try {
            // Read the size first, then decode a small copy to save memory
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }
            var scale = 1
            while (maxOf(options.outWidth, options.outHeight) / scale > 600) scale *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = scale
            val small = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }!!
            val file = File(context.filesDir, "img_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            picked(file.absolutePath)
        } catch (e: Exception) {
            Toast.makeText(context, "ছবি নেওয়া যায়নি", Toast.LENGTH_SHORT).show()
        }
    }
    TextButton({ pick.launch("image/*") }) { Text("🖼️ ছবি যোগ করুন") }
}
