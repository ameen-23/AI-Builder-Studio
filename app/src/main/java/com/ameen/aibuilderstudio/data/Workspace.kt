package com.ameen.aibuilderstudio.data

import com.ameen.aibuilderstudio.core.FileProtocol
import com.ameen.aibuilderstudio.core.GenFile
import java.io.File

class Workspace(private val base: File) {
    fun dir(projectId: Long) = File(base, "projects/$projectId").apply { mkdirs() }
    fun outputs(projectId: Long) = File(base, "outputs/$projectId").apply { mkdirs() }

    fun list(projectId: Long): List<String> {
        val d = dir(projectId)
        return d.walkTopDown().filter { it.isFile }.map { it.relativeTo(d).invariantSeparatorsPath }.sorted().toList()
    }

    fun file(projectId: Long, path: String) = File(dir(projectId), FileProtocol.safePath(path))

    fun write(projectId: Long, path: String, bytes: ByteArray) {
        file(projectId, path).apply { parentFile?.mkdirs() }.writeBytes(bytes)
    }

    fun write(projectId: Long, files: List<GenFile>) =
        files.forEach { write(projectId, it.path, it.content.toByteArray()) }

    fun meta(projectId: Long) = list(projectId).map {
        val f = file(projectId, it)
        FileMeta(projectId, it, f.length(), f.lastModified())
    }

    fun delete(projectId: Long) {
        dir(projectId).deleteRecursively()
        outputs(projectId).deleteRecursively()
    }
}
