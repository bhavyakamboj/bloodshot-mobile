package studio.bloodshot.core.storage

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import studio.bloodshot.core.*
import studio.bloodshot.core.document.*
import java.io.File
import kotlin.test.*

class ProjectStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `a new empty film is valid, listed and has its folders`() {
        for (c in Canvas.SIZES) for (rate in Project.RATES) {
            val f = tmp.store().create("Film", rate, Canvas(c.first, c.second))
            assertTrue(engine.validate(File(f.dir, "project.json")).ok)
            assertTrue(listOf("media", "proxies", "takes", "renders").all { File(f.dir, it).isDirectory })
        }
    }

    @Test fun `studio data never goes into the engine's file`() {
        val f = tmp.film()
        f.update { it.copy(title = "Secret title", shots = listOf(shot("s1", 0, 0, 48, listOf("name")))) }
        assertEquals(FILM.keys, f.log.document.keys)
        assertFalse("Secret title" in File(f.dir, "project.json").readText())
    }

    @Test fun `settings survive a restart`() {
        val f = tmp.film()
        f.update { it.copy(title = "New name", locks = setOf("name"), spendLimit = Money(5_000_000, "INR"), shots = listOf(shot("s1", 0, 0, 48, listOf("name")))) }
        assertEquals(f.project, tmp.store().open(f.project.id).project)
    }

    @Test fun `the list can be rebuilt from the folders`() {
        val a = MemoryIndex(); val f = tmp.film(tmp.store(a))
        f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
        val b = MemoryIndex(); val store = tmp.store(b)
        assertEquals(emptyMap(), store.rebuild()); assertEquals(a.all(), b.all())
        File(f.dir, "studio.json").writeText("{")
        assertEquals(setOf(f.project.id), tmp.store(b).rebuild().keys); assertEquals(emptyList(), b.all())
    }

    @Test fun `a changed shot goes back to review, others keep their status`() {
        val f = tmp.film()
        f.update { it.copy(shots = listOf(shot("s1", 0, 0, 48, listOf("name"), ShotStatus.APPROVED), shot("s2", 1, 48, 96, listOf("bye"), ShotStatus.APPROVED))) }
        f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
        assertEquals(listOf(ShotStatus.REVIEW, ShotStatus.APPROVED), f.project.shots.map { it.status })
        f.edit(f.log.head.id, "r2", "user", "Drop the end", ops("""[{"op":"remove","id":"bye"}]""")).done()
        assertEquals(ShotStatus.REVIEW, f.project.shot("s2")!!.status); assertEquals(emptyList(), f.project.shot("s2")!!.clipIds)
    }

    @Test fun `a snapshot keeps an earlier version, and a restart clears it`() {
        val f = tmp.film(); val first = f.log.head.id
        f.edit(first, "r1", "user", "Red", RED).done()
        val old = f.snapshot(first)!!; assertEquals("#FFFFFF", titleColor(obj(old.readText()))); assertEquals("#D62828", titleColor(obj(f.snapshot()!!.readText())))
        assertNull(f.snapshot("nope"))
        tmp.store().open(f.project.id); assertFalse(old.exists()); assertTrue(File(f.dir, "project.json").exists() && File(f.dir, "revisions.jsonl").exists())
    }

    @Test fun `broken settings are refused`() {
        val f = tmp.film(); val s = shot("s1", 0, 0, 48, listOf("name"))
        for (bad in listOf<(Project) -> Project>(
            { it.copy(title = "") }, { it.copy(title = "x".repeat(121)) }, { it.copy(rate = 30) }, { it.copy(headRevision = Ids.new()) },
            { it.copy(locks = setOf("nobody")) }, { it.copy(locks = setOf("kit")) }, { it.copy(shots = listOf(s, s.copy(id = "s2"))) },
            { it.copy(shots = listOf(s.copy(clipIds = listOf("nobody")))) }, { it.copy(shots = listOf(s.copy(selectedTakeId = "t"))) },
            { it.copy(takes = listOf(Take("t", "nobody", revisionId = "r", label = "A", origin = TakeOrigin.TIMELINE))) },
        )) assertFailsWith<IllegalArgumentException> { f.update(bad) }
        assertFailsWith<IllegalArgumentException> { Take("t", "s1", label = "A", origin = TakeOrigin.TIMELINE) }
        assertFailsWith<IllegalArgumentException> { Take("t", "s1", file = "../x.mp4", label = "A", origin = TakeOrigin.IMPORT) }
        assertFailsWith<IllegalArgumentException> { Take("t", "s1", file = "takes/x.mp4", label = "A", origin = TakeOrigin.CLOUD) }
        assertFailsWith<IllegalArgumentException> { s.advance(ShotStatus.APPROVED) }
        assertFailsWith<IllegalArgumentException> { Canvas(1000, 1000) }
        assertTrue(Canvas(3840, 2160).large)
    }

    @Test fun `a deleted film is gone`() {
        val i = MemoryIndex(); val s = tmp.store(i); val f = tmp.film(s)
        s.delete(f.project.id)
        assertEquals(emptyList(), i.all()); assertFalse(f.dir.exists())
    }
}
