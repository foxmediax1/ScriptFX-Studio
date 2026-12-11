package net.foxmediax.app.hud

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

object HudImageResolver {

    fun resolve(
        projectRoot: File,
        imagePath: String
    ): File? {
        return runCatching {
            if (
                imagePath.isBlank() ||
                imagePath.length > 240 ||
                imagePath.startsWith("/") ||
                imagePath.contains('\\') ||
                imagePath.contains(':') ||
                !imagePath.endsWith(".png", ignoreCase = true)
            ) {
                return null
            }

            val segments = imagePath.split('/')

            if (
                segments.any {
                    it.isBlank() ||
                            it == "." ||
                            it == ".." ||
                            it.startsWith(".")
                }
            ) {
                return null
            }

            val root = projectRoot.canonicalFile.toPath()

            if (
                !Files.isDirectory(
                    root,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {
                return null
            }

            val bases = listOf(
                root.resolve("hud"),
                root
            )

            for (base in bases) {
                val normalizedBase = base.normalize()

                if (!normalizedBase.startsWith(root)) {
                    continue
                }

                if (
                    normalizedBase != root &&
                    (
                            Files.isSymbolicLink(normalizedBase) ||
                                    !Files.isDirectory(
                                        normalizedBase,
                                        LinkOption.NOFOLLOW_LINKS
                                    )
                            )
                ) {
                    continue
                }

                var current: Path = normalizedBase
                var safe = true

                for ((index, segment) in segments.withIndex()) {
                    current = current.resolve(segment)

                    if (
                        Files.isSymbolicLink(current) ||
                        !Files.exists(
                            current,
                            LinkOption.NOFOLLOW_LINKS
                        )
                    ) {
                        safe = false
                        break
                    }

                    if (
                        index < segments.lastIndex &&
                        !Files.isDirectory(
                            current,
                            LinkOption.NOFOLLOW_LINKS
                        )
                    ) {
                        safe = false
                        break
                    }
                }

                if (
                    safe &&
                    Files.isRegularFile(
                        current,
                        LinkOption.NOFOLLOW_LINKS
                    )
                ) {
                    return current.toFile()
                }
            }

            null
        }.getOrNull()
    }
}