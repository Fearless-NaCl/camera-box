package com.cinetoolkit.pro

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cinetoolkit.pro.data.AppModuleTab
import com.cinetoolkit.pro.ui.MainViewModel
import com.cinetoolkit.pro.ui.components.EquipmentCapsuleBar
import com.cinetoolkit.pro.ui.components.EquipmentManagerDialog
import com.cinetoolkit.pro.ui.screens.DirectorViewfinderScreen
import com.cinetoolkit.pro.ui.screens.DofCalculatorScreen
import com.cinetoolkit.pro.ui.screens.ExposureNdScreen
import com.cinetoolkit.pro.ui.screens.FlashLightingScreen
import com.cinetoolkit.pro.ui.screens.StorageCalculatorScreen
import com.cinetoolkit.pro.ui.theme.CineBgBlack
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineCardDark
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineOrangeDim
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import com.cinetoolkit.pro.ui.theme.CineToolkitTheme
import com.cinetoolkit.pro.util.HapticsAndAudio

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val barColor = AndroidColor.parseColor("#0B0B0D")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(barColor),
            navigationBarStyle = SystemBarStyle.dark(barColor)
        )
        super.onCreate(savedInstanceState)

        setContent {
            CineToolkitTheme {
                NaClToolkitRootApp()
            }
        }
    }
}

@Composable
private fun NaClToolkitRootApp(
    mainViewModel: MainViewModel = viewModel()
) {
    val state by mainViewModel.uiState.collectAsState()
    val isRestored by mainViewModel.isRestored.collectAsState()
    var showEquipmentManager by remember { mutableStateOf(false) }

    if (!isRestored) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CineBgBlack)
        )
        return
    }

    // 20:9 原生横屏架构：左侧垂直工业导航栏 + 右侧(顶部单行器材条 + 宽屏工作区)
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(CineBgBlack)
            .systemBarsPadding()
    ) {
        IndustrialSideNavRail(
            currentTab = state.currentTab,
            onSelectTab = { mainViewModel.selectTab(it) }
        )

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(CineBorderGray)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            EquipmentCapsuleBar(
                state = state,
                onSelectBody = { mainViewModel.selectBody(it) },
                onSelectLens = { mainViewModel.selectLens(it) },
                onSelectFlash = { mainViewModel.selectFlash(it) },
                onSelectCard = { mainViewModel.selectCard(it) },
                onOpenManager = { showEquipmentManager = true }
            )

            HorizontalDivider(thickness = 1.dp, color = CineBorderGray)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            ) {
                when (state.currentTab) {
                    AppModuleTab.VIEWFINDER -> DirectorViewfinderScreen(state, mainViewModel)
                    AppModuleTab.DOF -> DofCalculatorScreen(state, mainViewModel)
                    AppModuleTab.FLASH -> FlashLightingScreen(state, mainViewModel)
                    AppModuleTab.EXPOSURE_ND -> ExposureNdScreen(state, mainViewModel)
                    AppModuleTab.STORAGE -> StorageCalculatorScreen(state, mainViewModel)
                }
            }
        }
    }

    if (showEquipmentManager) {
        EquipmentManagerDialog(
            state = state,
            viewModel = mainViewModel,
            onDismiss = { showEquipmentManager = false }
        )
    }
}

@Composable
private fun IndustrialSideNavRail(
    currentTab: AppModuleTab,
    onSelectTab: (AppModuleTab) -> Unit
) {
    val view = LocalView.current

    Column(
        modifier = Modifier
            .width(66.dp)
            .fillMaxHeight()
            .background(CineCardDark)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // 顶部 NaCl 工业角标
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CineBgBlack, RoundedCornerShape(4.dp))
                .border(1.dp, CineSignalOrange, RoundedCornerShape(4.dp))
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "NaCl",
                fontFamily = CineMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = CineSignalOrange
            )
        }

        AppModuleTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val shape = RoundedCornerShape(5.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (selected) CineOrangeDim else CineCardDark)
                    .border(
                        width = 1.dp,
                        color = if (selected) CineSignalOrange else CineBorderGray,
                        shape = shape
                    )
                    .clickable {
                        HapticsAndAudio.click(view)
                        onSelectTab(tab)
                    }
                    .padding(horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = tab.icon(),
                    contentDescription = tab.title,
                    tint = if (selected) CineSignalOrange else CineTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tab.title,
                    fontFamily = CineMonoFont,
                    fontSize = 9.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) CineColdWhite else CineTextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

private fun AppModuleTab.icon(): ImageVector = when (this) {
    AppModuleTab.VIEWFINDER -> Icons.Default.Videocam
    AppModuleTab.DOF -> Icons.Default.Straighten
    AppModuleTab.FLASH -> Icons.Default.FlashOn
    AppModuleTab.EXPOSURE_ND -> Icons.Default.Timer
    AppModuleTab.STORAGE -> Icons.Default.SdStorage
}
