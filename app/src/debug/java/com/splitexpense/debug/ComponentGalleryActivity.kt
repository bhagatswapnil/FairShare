package com.splitexpense.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.FairShareTheme
import com.splitexpense.ui.theme.ThemeMode
import com.splitexpense.ui.theme.palette

/** Debug-only gallery of the component kit (same samples as the @Previews). Not in release builds. */
class ComponentGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", false)
        val page = intent.getIntExtra("page", 0)
        setContent {
            FairShareTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.palette.bg).systemBarsPadding()) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (page == 0) {
                            Text("Card · text fields · chips", style = MaterialTheme.typography.titleSmall)
                            SampleCard(); SampleTextFields(); SampleChips()
                        } else {
                            Text("Buttons · segmented · money · rows · dialog", style = MaterialTheme.typography.titleSmall)
                            SampleButtons(); SampleSegmented(); SampleMoneyAndAvatars(); SampleRows(); SampleDialogBody()
                        }
                    }
                    SampleNav()
                }
            }
        }
    }
}
