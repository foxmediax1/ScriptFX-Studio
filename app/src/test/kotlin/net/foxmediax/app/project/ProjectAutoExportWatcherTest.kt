
package net.foxmediax.app.project

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectAutoExportWatcherTest {

    private val projectRoot = Path.of(
        "studio",
        "projects",
        "merchant_project"
    ).toAbsolutePath().normalize()

    @Test
    fun `npc directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("npc/merchant"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `dotted npc directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("npc/merchant.v2"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `nested resource directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("npc/merchant/customs/models"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `scenarios directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("scenarios"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `nested dotted scenario directory triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("scenarios/chapter.v2"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `quests directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("quests"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `nested quest directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("quests/chapter.v2"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `triggers directory deletion triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("triggers"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `runtime trigger definition file triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("triggers/forest_enter.json"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `uppercase json trigger extension triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("triggers/forest_enter.JSON"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `hidden trigger definition does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("triggers/.draft.json"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `unsupported trigger file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("triggers/README.txt"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `unrelated directory does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("assets/portraits"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `dotted filename is not treated as directory`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("npc/merchant.v2"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `runtime script file triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("scenarios/intro.sfxs"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `npc model file triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "npc/merchant/customs/models/merchant.geo.json"
                ),
                isDirectory = false
            )
        )
    }

    @Test
    fun `runtime quest file triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("quests/intro.fxquest"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `nested runtime quest file triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("quests/chapter/intro.fxquest"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `unsupported quest file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("quests/README.txt"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `hidden quest file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("quests/.draft.fxquest"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `unrelated file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("README.txt"),
                isDirectory = false
            )
        )
    }

    @Test
    fun `hidden studio file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "npc/merchant/.internal.json"
                ),
                isDirectory = false
            )
        )
    }

    @Test
    fun `path outside project is rejected`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.parent.resolve("outside/scripts/main.sfxs"),
                isDirectory = false
            )
        )
    }
}
