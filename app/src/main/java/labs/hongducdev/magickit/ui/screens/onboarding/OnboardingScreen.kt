package labs.hongducdev.magickit.ui.screens.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.R
import labs.hongducdev.magickit.core.quickshare.QuickSharePermissions
import labs.hongducdev.magickit.ui.core.containers.RoundedCardContainer
import labs.hongducdev.magickit.ui.theme.GoogleSansFlexRounded
import labs.hongducdev.magickit.update.ApkInstaller
import labs.hongducdev.magickit.utils.AppPermissionSnapshot
import labs.hongducdev.magickit.utils.HapticUtil
import labs.hongducdev.magickit.utils.PermissionAndPowerHelper
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.round

enum class OnboardingStep { WELCOME, PERMISSIONS }

@Composable
fun OnboardingScreen(
    magicOsLaunchConfirmed: Boolean,
    initialStep: OnboardingStep = OnboardingStep.WELCOME,
    onMagicOsLaunchOpened: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var step by remember(initialStep) { mutableStateOf(initialStep) }
    var snapshot by remember { mutableStateOf(PermissionAndPowerHelper.readSnapshot(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = PermissionAndPowerHelper.readSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        snapshot = PermissionAndPowerHelper.readSnapshot(context)
        if (!granted) {
            PermissionAndPowerHelper.openNotificationSettings(context)
        }
    }

    val audioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        snapshot = PermissionAndPowerHelper.readSnapshot(context)
    }

    val quickShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        snapshot = PermissionAndPowerHelper.readSnapshot(context)
    }

    BackHandler(enabled = step == OnboardingStep.PERMISSIONS) {
        HapticUtil.performVirtualKeyHaptic(view)
        if (initialStep == OnboardingStep.WELCOME) {
            step = OnboardingStep.WELCOME
        } else {
            onFinished()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                if (targetState.ordinal > initialState.ordinal) {
                    (slideInHorizontally { it } + fadeIn(tween(360)))
                        .togetherWith(slideOutHorizontally { -it } + fadeOut(tween(360)))
                } else {
                    (slideInHorizontally { -it } + fadeIn(tween(360)))
                        .togetherWith(slideOutHorizontally { it } + fadeOut(tween(360)))
                }
            },
            label = "OnboardingStepTransition",
        ) { currentStep ->
            when (currentStep) {
                OnboardingStep.WELCOME -> {
                    WelcomeStep(
                        onNext = {
                            HapticUtil.performVirtualKeyHaptic(view)
                            step = OnboardingStep.PERMISSIONS
                        },
                    )
                }

                OnboardingStep.PERMISSIONS -> {
                    PermissionsStep(
                        snapshot = snapshot,
                        magicOsLaunchConfirmed = magicOsLaunchConfirmed,
                        showBackToWelcome = initialStep == OnboardingStep.WELCOME,
                        onAllowOverlay = {
                            PermissionAndPowerHelper.openOverlayPermissionSettings(context)
                        },
                        onAllowNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                PermissionAndPowerHelper.openNotificationSettings(context)
                            }
                        },
                        onAllowBattery = {
                            PermissionAndPowerHelper.openBatteryOptimizationSettings(context)
                        },
                        onOpenHonorAppLaunch = {
                            PermissionAndPowerHelper.openHonorAppLaunchSettings(context)
                            onMagicOsLaunchOpened()
                        },
                        onAllowAudio = {
                            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onAllowQuickShare = {
                            val missing = QuickSharePermissions.missingPermissions(context)
                            if (missing.isNotEmpty()) {
                                quickShareLauncher.launch(missing.toTypedArray())
                            } else {
                                snapshot = PermissionAndPowerHelper.readSnapshot(context)
                            }
                        },
                        onAllowInstallPackages = {
                            ApkInstaller.openUnknownSourcesSettings(context)
                        },
                        onBack = {
                            HapticUtil.performVirtualKeyHaptic(view)
                            if (initialStep == OnboardingStep.WELCOME) {
                                step = OnboardingStep.WELCOME
                            } else {
                                onFinished()
                            }
                        },
                        onFinish = {
                            HapticUtil.performHeavyHaptic(view)
                            onFinished()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(
    onNext: () -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val rotationAnimatable = remember { Animatable(0f) }
    var center by remember { mutableStateOf(Offset.Zero) }

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.statusBarsPadding())
            Spacer(Modifier.weight(1f))

            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "MagicKit",
                modifier = Modifier
                    .size(220.dp)
                    .onSizeChanged { center = Offset(it.width / 2f, it.height / 2f) }
                    .pointerInput(Unit) {
                        val majorStep = 60f
                        val minorStep = 3f
                        var rotation = 0f
                        var lastMajor = 0
                        var lastMinor = 0
                        detectDragGestures(
                            onDragStart = {
                                scope.launch { rotationAnimatable.stop() }
                                rotation = rotationAnimatable.value
                                lastMajor = round(rotation / majorStep).toInt()
                                lastMinor = round(rotation / minorStep).toInt()
                            },
                            onDrag = { change, _ ->
                                val oldAngle = atan2(
                                    change.previousPosition.y - center.y,
                                    change.previousPosition.x - center.x,
                                )
                                val newAngle = atan2(
                                    change.position.y - center.y,
                                    change.position.x - center.x,
                                )
                                var delta = (newAngle - oldAngle) * 180 / PI
                                if (delta > 180) delta -= 360
                                if (delta < -180) delta += 360
                                rotation += delta.toFloat()

                                val minor = round(rotation / minorStep).toInt()
                                if (minor != lastMinor) {
                                    HapticUtil.performSliderHaptic(view)
                                    lastMinor = minor
                                }
                                lastMajor = round(rotation / majorStep).toInt()
                                scope.launch { rotationAnimatable.snapTo(rotation) }
                            },
                            onDragEnd = {
                                scope.launch {
                                    rotationAnimatable.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow,
                                        ),
                                    ) {
                                        val major = round(value / majorStep).toInt()
                                        if (major != lastMajor) {
                                            HapticUtil.performLightHaptic(view)
                                            lastMajor = major
                                        }
                                    }
                                    rotation = 0f
                                    lastMajor = 0
                                    lastMinor = 0
                                }
                            },
                        )
                    }
                    .graphicsLayer { rotationZ = rotationAnimatable.value },
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "Chào mừng đến với MagicKit",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = GoogleSansFlexRounded,
                    fontWeight = FontWeight.Bold,
                ),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = "Bộ công cụ tối ưu Honor MagicOS: Circle to Search, Ok Google offline, giữ thanh điều hướng và Quick Share LAN.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = "Bước tiếp theo sẽ hướng dẫn cấp các quyền cần thiết để lớp phủ, giọng nói, Quick Share và cập nhật hoạt động ổn định trên MagicOS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(16.dp))
        }

        Button(
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp)
                .height(56.dp),
            shape = RoundedCornerShape(20.dp),
        ) {
            Text(
                text = "Bắt đầu thiết lập",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PermissionsStep(
    snapshot: AppPermissionSnapshot,
    magicOsLaunchConfirmed: Boolean,
    showBackToWelcome: Boolean,
    onAllowOverlay: () -> Unit,
    onAllowNotifications: () -> Unit,
    onAllowBattery: () -> Unit,
    onOpenHonorAppLaunch: () -> Unit,
    onAllowAudio: () -> Unit,
    onAllowQuickShare: () -> Unit,
    onAllowInstallPackages: () -> Unit,
    onBack: () -> Unit,
    onFinish: () -> Unit,
) {
    val view = LocalView.current
    val summary = snapshot.readinessSummary(magicOsLaunchConfirmed = magicOsLaunchConfirmed)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.statusBarsPadding())
            Spacer(Modifier.height(24.dp))

            Text(
                text = "Cấp quyền hoạt động đầy đủ",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = GoogleSansFlexRounded,
                    fontWeight = FontWeight.Bold,
                ),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Bạn có thể cấp ngay các quyền bên dưới hoặc bỏ qua để bật lại bất cứ lúc nào trong Cài đặt.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            Spacer(Modifier.height(14.dp))

            Surface(
                color = if (summary.isFullyReady) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(100.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (summary.isFullyReady) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = if (summary.isFullyReady) {
                            "Đã sẵn sàng đầy đủ (${summary.completedCount}/${summary.totalCount})"
                        } else {
                            "Đã hoàn tất ${summary.completedCount}/${summary.totalCount} mục"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (summary.isFullyReady) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            RoundedCardContainer(
                title = "Quyền cốt lõi & Chạy nền (MagicOS)",
                spacing = 2.dp,
                cornerRadius = 24.dp,
            ) {
                OnboardingPermissionCard(
                    icon = Icons.Rounded.Layers,
                    title = "Hiển thị trên ứng dụng khác",
                    usage = "Cần thiết cho cử chỉ giữ thanh điều hướng kích hoạt Circle to Search và hiệu ứng ánh sáng viền kiểu YOYO (không dùng Trợ năng).",
                    done = snapshot.hasOverlayPermission,
                    actionLabel = "Cấp quyền",
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onAllowOverlay()
                    },
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.Notifications,
                    title = "Thông báo",
                    usage = "Dùng để nhập mã ghép nối Wireless ADB trực tiếp trên thanh thông báo và hiển thị trạng thái dịch vụ chạy nền.",
                    done = snapshot.hasNotificationPermission,
                    actionLabel = "Cho phép",
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onAllowNotifications()
                    },
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Bỏ qua tối ưu hóa pin",
                    usage = "Ngăn Android Doze và Honor PowerGenie đóng băng lớp phủ thanh điều hướng và dịch vụ Ok Google khi chạy nền.",
                    done = snapshot.isIgnoringBatteryOptimizations,
                    actionLabel = "Cho phép",
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onAllowBattery()
                    },
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.RocketLaunch,
                    title = if (snapshot.isHonorOrHuaweiDevice) {
                        "Khởi chạy ứng dụng MagicOS"
                    } else {
                        "Khởi chạy nền (OEM / Pin)"
                    },
                    usage = "Chuyển MagicKit sang 'Quản lý thủ công' → bật Tự khởi chạy & Chạy ngầm để không bị tắt sau khi khóa màn hình.",
                    done = magicOsLaunchConfirmed,
                    actionLabel = "Mở cài đặt",
                    allowReopenWhenDone = true,
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onOpenHonorAppLaunch()
                    },
                )
            }

            Spacer(Modifier.height(16.dp))

            RoundedCardContainer(
                title = "Trợ lý giọng nói, Quick Share & Cập nhật",
                spacing = 2.dp,
                cornerRadius = 24.dp,
            ) {
                OnboardingPermissionCard(
                    icon = Icons.Rounded.Mic,
                    title = "Micro (Ok Google offline)",
                    usage = "Cho phép MagicKit lắng nghe lệnh \"Ok Google / Hey Google\" hoàn toàn offline bằng Vosk.",
                    done = snapshot.hasAudioPermission,
                    actionLabel = "Cho phép",
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onAllowAudio()
                    },
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.Share,
                    title = "Thiết bị lân cận & Bluetooth",
                    usage = "Tìm và truyền tệp tốc độ cao giữa điện thoại và máy tính qua Quick Share LAN.",
                    done = snapshot.hasQuickSharePermissions,
                    actionLabel = "Cho phép",
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onAllowQuickShare()
                    },
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "Cài đặt bản cập nhật ứng dụng",
                    usage = "Cho phép cài trực tiếp tệp APK phát hành mới nhất từ GitHub ngay trong MagicKit.",
                    done = snapshot.canInstallPackages,
                    actionLabel = "Cấp quyền",
                    onAction = {
                        HapticUtil.performVirtualKeyHaptic(view)
                        onAllowInstallPackages()
                    },
                )
            }

            Spacer(Modifier.height(20.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (showBackToWelcome) "Quay lại" else "Đóng",
                    modifier = Modifier.size(22.dp),
                )
            }

            Button(
                onClick = onFinish,
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text(
                    text = if (summary.isCoreReady) "Hoàn tất" else "Tiếp tục (bật sau)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun OnboardingPermissionCard(
    icon: ImageVector,
    title: String,
    usage: String,
    done: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    allowReopenWhenDone: Boolean = false,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceBright,
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (done && allowReopenWhenDone) {
                    Modifier.clickable(onClick = onAction)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (done) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (done) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = usage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (done) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Đã cấp",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                FilledTonalButton(
                    onClick = onAction,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
