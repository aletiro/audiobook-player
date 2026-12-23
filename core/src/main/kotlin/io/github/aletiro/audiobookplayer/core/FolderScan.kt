package io.github.aletiro.audiobookplayer.core

data class FileEntry(val name: String, val uri: String, val modifiedAt: Long = 0, val size: Long = 0)

data class FolderEntry(
    val name: String,
    val files: List<FileEntry> = emptyList(),
    val folders: List<FolderEntry> = emptyList(),
)

data class FoundBook(
    /** Path below the library folder. It stays the same if the library moves to another phone. */
    val id: String,
    val name: String,
    val audio: List<FileEntry>,
    val image: FileEntry?,
)

/**
 * Turns the library folder into books:
 * - a folder with audio in it is one book, at any depth;
 * - "CD 1", "Disc 2" and similar folders belong to the book above them;
 * - an audio file directly in the library folder is a book of its own.
 */
object FolderScan {
    private val audioTypes = setOf("m4b", "m4a", "mp4", "mp3", "aac", "flac", "opus", "ogg", "oga")
    private val imageTypes = setOf("jpg", "jpeg", "png", "webp")
    private val coverNames = listOf("cover", "folder", "front")
    private val discName = Regex("""^(cd|dis[ck]|disque|disco|teil|part|side)[\s_.-]*\d+\b.*""", RegexOption.IGNORE_CASE)

    fun books(root: FolderEntry): List<FoundBook> {
        val images = root.files.filter(::isImage)
        val loose = root.files.filter(::isAudio).map { file ->
            val stem = file.name.substringBeforeLast('.')
            FoundBook(file.name, stem, listOf(file), images.firstOrNull { it.name.substringBeforeLast('.').equals(stem, true) })
        }
        return (loose + root.folders.flatMap { visit(it, it.name) }).sortedWith(compareBy(NaturalOrder) { it.name })
    }

    private fun visit(folder: FolderEntry, path: String): List<FoundBook> {
        val folders = folder.folders.filterNot { it.name.startsWith(".") }.sortedWith(compareBy(NaturalOrder) { it.name })
        val (discs, others) = folders.partition { discName.matches(it.name) }
        val own = folder.files.filter(::isAudio).sorted()
        val audio = own + discs.flatMap { it.files.filter(::isAudio).sorted() }
        val image = cover(folder.files) ?: discs.firstNotNullOfOrNull { cover(it.files) }
        val book = if (audio.isEmpty()) emptyList() else listOf(FoundBook(path, folder.name, audio, image))
        return book +
            discs.flatMap { d -> d.folders.flatMap { visit(it, "$path/${d.name}/${it.name}") } } +
            others.flatMap { visit(it, "$path/${it.name}") }
    }

    private fun List<FileEntry>.sorted() = sortedWith(compareBy(NaturalOrder) { it.name })

    private fun cover(files: List<FileEntry>): FileEntry? {
        val images = files.filter(::isImage).sorted()
        return coverNames.firstNotNullOfOrNull { name ->
            images.firstOrNull { it.name.substringBeforeLast('.').equals(name, ignoreCase = true) }
        } ?: images.firstOrNull()
    }

    private fun isAudio(f: FileEntry) = !f.name.startsWith(".") && extension(f) in audioTypes
    private fun isImage(f: FileEntry) = !f.name.startsWith(".") && extension(f) in imageTypes
    private fun extension(f: FileEntry) = f.name.substringAfterLast('.', "").lowercase()
}

/** Sorts "Chapter 2" before "Chapter 10". */
object NaturalOrder : Comparator<String> {
    private val parts = Regex("""\d+|\D+""")

    override fun compare(a: String, b: String): Int {
        val x = parts.findAll(a.lowercase()).map { it.value }.toList()
        val y = parts.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val c = if (x[i][0].isDigit() && y[i][0].isDigit()) {
                x[i].toBigInteger().compareTo(y[i].toBigInteger())
            } else {
                x[i].compareTo(y[i])
            }
            if (c != 0) return c
        }
        return if (x.size != y.size) x.size.compareTo(y.size) else a.compareTo(b)
    }
}
