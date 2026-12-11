package com.tajchert.trefoil.ui

import com.tajchert.trefoil.core.model.RemoteFileReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilePreviewTest {
    @Test
    fun recognizesPathOnlyOutputsAndTypedAttachments() {
        assertEquals(FilePreview.Html, RemoteFileReference(fileName = "report.HTML").previewKind())
        assertEquals(FilePreview.Audio, RemoteFileReference(fileName = "track", mimeType = "audio/flac").previewKind())
        assertEquals(FilePreview.Video, RemoteFileReference(fileName = "clip.webm", mimeType = "application/octet-stream").previewKind())
        assertNull(RemoteFileReference(fileName = "package.apk").previewKind())
    }
}
