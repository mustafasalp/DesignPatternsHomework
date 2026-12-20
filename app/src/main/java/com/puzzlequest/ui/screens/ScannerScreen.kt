package com.puzzlequest.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.puzzlequest.data.scanner.QrScannerCodeAdapter
import com.puzzlequest.domain.adapter.StationCodeSource
import com.puzzlequest.domain.model.GameActionResult
import com.puzzlequest.ui.state.GameUiState
import java.util.concurrent.Executors

private enum class CameraUiState {
    UNAVAILABLE,
    PERMISSION_REQUIRED,
    PERMISSION_DENIED,
    LOADING,
    ACTIVE,
    ERROR
}

@Composable
fun ScannerScreen(
    uiState: GameUiState,
    onCodeSourceScanned: (StationCodeSource) -> GameActionResult,
    onManualCodeSubmitted: (String) -> GameActionResult,
    onStartNewGame: () -> Unit
) {
    val context = LocalContext.current
    var manualCode by rememberSaveable { mutableStateOf("") }
    var lastScanResult by remember { mutableStateOf<GameActionResult?>(null) }

    val hasCameraFeature = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var cameraUiState by remember {
        mutableStateOf(
            when {
                !hasCameraFeature -> CameraUiState.UNAVAILABLE
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED -> CameraUiState.LOADING
                else -> CameraUiState.PERMISSION_REQUIRED
            }
        )
    }
    var cameraErrorMessage by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraUiState = if (granted) {
            cameraErrorMessage = null
            CameraUiState.LOADING
        } else {
            CameraUiState.PERMISSION_DENIED
        }
    }

    LaunchedEffect(Unit) {
        if (hasCameraFeature && cameraUiState == CameraUiState.PERMISSION_REQUIRED) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (uiState.activeSession == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Önce bir oyun oturumu başlatın",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "İstasyon QR kodlarını taratmadan veya elle girmeden önce aktif bir oturum gereklidir.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onStartNewGame) {
                Text("Yeni Oyun Başlat")
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
                contentAlignment = Alignment.Center
            ) {
                when (cameraUiState) {
                    CameraUiState.UNAVAILABLE -> CameraStatusCard(
                        icon = Icons.Default.CameraAlt,
                        title = "Kamera Kullanılamıyor",
                        description = "Bu cihazda/emülatörde kullanılabilir kamera algılanmadı. Aşağıdaki elle istasyon kodu girişini aynı kurallarla kullanabilirsiniz."
                    )

                    CameraUiState.PERMISSION_REQUIRED -> CameraStatusCard(
                        icon = Icons.Default.CameraAlt,
                        title = "Kamera İzni Gerekli",
                        description = "QR kodlarını canlı taramak için kamera izni verin veya aşağıdaki elle kod girişini kullanın.",
                        actionLabel = "Kamera İzni İste",
                        onAction = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                    )

                    CameraUiState.PERMISSION_DENIED -> CameraStatusCard(
                        icon = Icons.Default.ErrorOutline,
                        title = "Kamera İzni Reddedildi",
                        description = "Kamera erişimi olmadan QR tarama çalışmaz. Tekrar izin verebilir veya aşağıdaki elle kod girişini kullanabilirsiniz.",
                        actionLabel = "Tekrar İzin İste",
                        onAction = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                    )

                    CameraUiState.ERROR -> CameraStatusCard(
                        icon = Icons.Default.ErrorOutline,
                        title = "Kamera Başlatılamadı",
                        description = cameraErrorMessage ?: "Beklenmeyen kamera hatası oluştu. Elle giriş alanını kullanabilirsiniz.",
                        actionLabel = "Yeniden Dene",
                        onAction = {
                            cameraErrorMessage = null
                            cameraUiState = CameraUiState.LOADING
                        }
                    )

                    CameraUiState.LOADING, CameraUiState.ACTIVE -> {
                        QrCameraPreview(
                            onCameraReady = { cameraUiState = CameraUiState.ACTIVE },
                            onCameraError = { message ->
                                cameraErrorMessage = message
                                cameraUiState = CameraUiState.ERROR
                            },
                            onQrBarcodeDetected = { barcode ->
                                val result = onCodeSourceScanned(QrScannerCodeAdapter(barcode))
                                lastScanResult = result
                            }
                        )
                        if (cameraUiState == CameraUiState.LOADING) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }

        lastScanResult?.let { result ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (result.success) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (result.success) "İstasyon Doğrulandı" else "Etkinleştirme Reddedildi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (result.unmetPrerequisites.isNotEmpty()) {
                        Text(
                            text = "Eksik önkoşullar: ${result.unmetPrerequisites.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Elle İstasyon Kodu Girişi",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "QR taramayla aynı Adapter doğrulama ve durum kurallarını kullanır. Örnek: PUZZLE:S1:T1",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text("İstasyon Kodu") },
                    placeholder = { Text("PUZZLE:S1:T1") },
                    leadingIcon = { Icon(Icons.Default.QrCode2, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        lastScanResult = onManualCodeSubmitted(manualCode)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kodu Doğrula ve Başlat")
                }
                Text(
                    text = "İstasyon kodları doğru cevabı içermez. Hatalı veya yanlış senaryoya ait kodlar puanınızı ya da yanlış deneme sayınızı değiştirmez.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CameraStatusCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            OutlinedButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun QrCameraPreview(
    onCameraReady: () -> Unit,
    onCameraError: (String) -> Unit,
    onQrBarcodeDetected: (Barcode) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }

    var lastScannedRaw by remember { mutableStateOf<String?>(null) }
    var lastScanTimestamp by remember { mutableLongStateOf(0L) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null

        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                boundProvider = cameraProvider

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage == null) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    val inputImage = InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees
                    )
                    barcodeScanner.process(inputImage)
                        .addOnSuccessListener { barcodes ->
                            val firstQr = barcodes.firstOrNull() ?: return@addOnSuccessListener
                            val raw = firstQr.rawValue ?: return@addOnSuccessListener
                            val now = System.currentTimeMillis()
                            if (raw != lastScannedRaw || now - lastScanTimestamp > 2_000L) {
                                lastScannedRaw = raw
                                lastScanTimestamp = now
                                onQrBarcodeDetected(firstQr)
                            }
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
                onCameraReady()
            } catch (ex: Exception) {
                onCameraError("Kamera bağlanamadı: ${ex.message ?: "Bilinmeyen hata"}")
            }
        }

        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            boundProvider?.unbindAll()
            barcodeScanner.close()
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}
