package com.book.player.discovery.download

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads into the user's SAF-picked library folder.
 *
 * Raw `File` writes fail with EPERM under scoped storage even though the
 * folder was picked by the user — the persistable tree-URI grant only
 * applies to DocumentsContract/ContentResolver writes. So every step here
 * (find-or-create subfolder, stream to `name.part`, atomic rename) goes
 * through the ContentResolver with the persisted `library_tree_uri` grant.
 */
object SafDownload {

    fun mimeFor(fileName: String): String =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "m4b", "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> "application/octet-stream"
        }

    /**
     * Streams [url] to `<tree>/<subfolder>/<fileName>`, reporting progress.
     * Throws [RestrictedException] on 401/403, [DownloadException] otherwise.
     */
    suspend fun download(
        resolver: ContentResolver,
        client: OkHttpClient,
        url: String,
        treeUriStr: String,
        subfolder: String,
        fileName: String,
        onProgress: (read: Long, total: Long) -> Unit
    ): Unit = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(treeUriStr)
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        val subDoc = findChild(resolver, treeUri, rootId, subfolder)
            ?: DocumentsContract.createDocument(
                resolver, rootDoc, DocumentsContract.Document.MIME_TYPE_DIR, subfolder
            )
            ?: throw DownloadException("Couldn't create the book folder")
        val subId = DocumentsContract.getDocumentId(subDoc)

        // Re-run safety: a leftover .part from a cancelled run must not linger.
        findChild(resolver, treeUri, subId, "$fileName.part")?.let { stale ->
            try {
                DocumentsContract.deleteDocument(resolver, stale)
            } catch (_: Exception) {
            }
        }
        val partUri = DocumentsContract.createDocument(
            resolver, subDoc, mimeFor(fileName), "$fileName.part"
        ) ?: throw DownloadException("Couldn't create the file")
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BookPlayer/0.9 (local-first audiobook player)")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (resp.code == 403 || resp.code == 401) throw RestrictedException()
                    throw DownloadException("Server refused (${resp.code})")
                }
                val body = resp.body ?: throw DownloadException("Empty response")
                val total = body.contentLength()
                var read = 0L
                body.byteStream().use { input ->
                    val out = resolver.openOutputStream(partUri)
                        ?: throw DownloadException("Couldn't open the file")
                    out.use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            read += n
                            onProgress(read, total)
                        }
                    }
                }
                onProgress(read, total)
            }
            DocumentsContract.renameDocument(resolver, partUri, fileName)
                ?: throw DownloadException("Couldn't save the file")
        } catch (e: Exception) {
            Log.e("DiscoveryDl", "saf download failed url=$url", e)
            try {
                DocumentsContract.deleteDocument(resolver, partUri)
            } catch (_: Exception) {
            }
            throw e
        }
    }

    /** True when a document with [displayName] already exists under [parentDocId]. */
    fun exists(
        resolver: ContentResolver,
        treeUriStr: String,
        subfolder: String,
        fileName: String
    ): Boolean {
        return try {
            val treeUri = Uri.parse(treeUriStr)
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val sub = findChild(resolver, treeUri, rootId, subfolder) ?: return false
            findChild(resolver, treeUri, DocumentsContract.getDocumentId(sub), fileName) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun findChild(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        displayName: String
    ): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        resolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            ),
            null, null, null
        )?.use { c ->
            val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (c.moveToNext()) {
                if (c.getString(nameIdx) == displayName) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(idIdx))
                }
            }
        }
        return null
    }
}
