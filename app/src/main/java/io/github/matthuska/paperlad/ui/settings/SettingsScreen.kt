package io.github.matthuska.paperlad.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.matthuska.paperlad.AppInfo
import io.github.matthuska.paperlad.ui.components.TooltipIconButton

/**
 * M3 pattern for a secondary screen: a large top app bar that collapses as
 * the content scrolls, an up button, and grouped list items under section
 * headers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(appInfo: AppInfo, onBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    TooltipIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            // "Server" section (URL, token, Test connection) arrives in step 3.
            SectionHeader("About")
            InfoItem(Icons.Outlined.Info, "Version", appInfo.versionName)
            InfoItem(Icons.Outlined.Numbers, "Build", appInfo.buildNumber.toString())
            InfoItem(Icons.Outlined.Commit, "Commit", appInfo.commit)
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun InfoItem(icon: ImageVector, label: String, value: String) {
    ListItem(
        supportingContent = { Text(value) },
        leadingContent = { Icon(icon, contentDescription = null) },
    ) {
        Text(label)
    }
}
