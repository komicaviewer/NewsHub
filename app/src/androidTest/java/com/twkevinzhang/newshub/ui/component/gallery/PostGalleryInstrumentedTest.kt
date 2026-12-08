package com.twkevinzhang.newshub.ui.component.gallery

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post

@RunWith(AndroidJUnit4::class)
class PostGalleryInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun caption_expandsOnTap_andCollapsesOnSecondTap() {
        composeRule.setContent {
            MaterialTheme {
                PostGallery(post = longPost(), onDismissRequest = {})
            }
        }

        composeRule.onNodeWithTag(GalleryCaptionTag).assertIsDisplayed().performClick()
        composeRule.onNodeWithTag(GalleryExpandedContentTag).assertIsDisplayed().performClick()
        composeRule.onNodeWithTag(GalleryCaptionTag).assertIsDisplayed()
    }

    private fun longPost() = Post(
        id = "gallery-caption-test",
        author = "tester",
        createdAt = null,
        thumbnail = null,
        content = buildList {
            add(Paragraph.ImageInfo(raw = "https://example.invalid/test.jpg"))
            repeat(40) { index ->
                add(Paragraph.Text("Paragraph $index with enough content to need more than three lines."))
            }
        },
        comments = emptyList(),
    )
}
