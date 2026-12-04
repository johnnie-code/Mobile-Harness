package com.jarves.mh.ui

import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class ChatMediaContractsTest {
    @Test fun cameraGetsUniquePrivateWritableUrisAndExplicitOutputGrant() {
        val context=RuntimeEnvironment.getApplication()
        val first=createCameraPhotoUri(context);val second=createCameraPhotoUri(context)
        assertNotEquals(first,second);assertEquals("content",first.scheme);assertEquals(context.packageName+".files",first.authority)
        context.contentResolver.openOutputStream(first)!!.use {it.write(byteArrayOf(1,2,3))}
        assertArrayEquals(byteArrayOf(1,2,3),context.contentResolver.openInputStream(first)!!.use {it.readBytes()})
        val intent=ActivityResultContracts.TakePicture().createIntent(context,first)
        assertEquals(first,intent.getParcelableExtra<android.net.Uri>(android.provider.MediaStore.EXTRA_OUTPUT))
    }
    @Test fun galleryUsesSystemImageSelectionAndCancellationHasNoAttachment() {
        val context=RuntimeEnvironment.getApplication()
        val picker=ActivityResultContracts.PickMultipleVisualMedia(5)
        val intent=picker.createIntent(context,PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        assertEquals("image/*",intent.type)
        assertTrue(picker.parseResult(android.app.Activity.RESULT_CANCELED,null).isEmpty())
        assertFalse(ActivityResultContracts.TakePicture().parseResult(android.app.Activity.RESULT_CANCELED,null))
    }
}
