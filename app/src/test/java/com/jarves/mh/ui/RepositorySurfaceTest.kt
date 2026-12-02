package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import org.robolectric.annotation.GraphicsMode
import android.graphics.Bitmap
import java.io.File
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.jarves.mh.runtime.RepositoryBranchState
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RepositorySurfaceTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: android.view.View
    private fun shot(name: String) {
        compose.runOnIdle {
            val root=view.rootView
            val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val file=File("../docs/releases/1.0.25/repository-evidence/$name.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    @Test fun branchCreationUsesExplicitNamedActionWith48dpTarget() {
        val changes=mutableListOf<Pair<String,Boolean>>()
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.DARK) {Surface {Column(Modifier.verticalScroll(rememberScrollState())) {
            RepositoryContext(RepositoryUiState(branches=RepositoryBranchState("dev",listOf("dev","feature"),false)),false,{},
                {name,create->changes.add(name to create)},{},{})
        }}}}
        compose.onNodeWithText("New branch from here").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("feature/phone")
        compose.onNodeWithText("Create and switch").performScrollTo().assertHeightIsAtLeast(48.dp)
        shot("repository-dark-create")
        compose.onNodeWithText("Create and switch").performClick()
        compose.runOnIdle {assertEquals(listOf("feature/phone" to true),changes)}
    }
    @Test fun issueFailureRetriesIssueLoadingWithoutDiscardingLocalBranch() {
        var retries=0
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Surface {Column(Modifier.verticalScroll(rememberScrollState())) {
            RepositoryContext(RepositoryUiState(branches=RepositoryBranchState("dev",listOf("dev"),false),
                operation="Loading issues and pull requests…",error="Couldn’t load GitHub issues. Check your connection and try again."),false,{}, {_,_->}, {retries++},{})
        }}}}
        compose.onNodeWithText("Current branch · dev").assertIsDisplayed()
        shot("repository-light-retry")
        compose.onNodeWithText("Try again").assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {assertEquals(1,retries)}
    }
}
