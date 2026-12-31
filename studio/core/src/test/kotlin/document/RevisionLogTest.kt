package studio.bloodshot.core.document

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import studio.bloodshot.core.*
import studio.bloodshot.core.storage.*
import java.io.File
import kotlin.test.*

class RevisionLogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `an edit becomes a revision and changes the film`() {
        val f = tmp.film(); val first = f.log.head
        val r = f.edit(first.id, "r1", "ai:claude", "Make the title red", RED).done()
        assertEquals(first.id, r.revision.parentId)
        assertEquals("#D62828", titleColor(f.log.document))
        assertEquals(r.revision.id, f.project.headRevision)
        assertEquals(engine.validate(File(f.dir, "project.json")).revision, r.revision.film, "our file must be the film the engine approved")
    }

    @Test fun `an edit based on an old revision is refused as stale`() {
        val f = tmp.film(); val first = f.log.head
        f.edit(first.id, "r1", "user", "Red", RED).done()
        val r = f.edit(first.id, "r2", "ai:x", "Trim", ops("""[{"op":"remove","id":"bye"}]"""))
        assertEquals(EditResult.Stale(f.log.head.id), r)
        assertEquals(2, f.log.revisions.size)
    }

    @Test fun `a repeated request returns the first result and changes nothing`() {
        val f = tmp.film(); val first = f.log.head
        val a = f.edit(first.id, "r1", "user", "Red", RED).done()
        // Even with the old base, and even if the content differs.
        val b = f.edit(first.id, "r1", "user", "Something else", ops("""[{"op":"remove","id":"bye"}]""")).done()
        assertTrue(b.repeated); assertEquals(a.revision, b.revision); assertEquals(2, f.log.revisions.size)
    }

    @Test fun `if one operation fails none are kept`() {
        val f = tmp.film(); val before = File(f.dir, "project.json").readText()
        val r = f.edit(f.log.head.id, "r1", "user", "Two edits", ops("""[{"op":"patch","media":"title","props":{"color":"#D62828"}},{"op":"remove","id":"nobody"}]"""))
        assertIs<EditResult.Refused>(r); assertEquals("ops[1]", r.at)
        assertEquals(before, File(f.dir, "project.json").readText()); assertEquals(1, f.log.revisions.size)
    }

    @Test fun `a check can refuse an accepted edit before it is saved`() {
        val f = tmp.film(); val before = File(f.dir, "project.json").readText()
        assertIs<EditResult.Refused>(f.edit(f.log.head.id, "r1", "ai:x", "Red", RED) { _, _ -> EditResult.Refused("locked", "no") })
        assertEquals(before, File(f.dir, "project.json").readText()); assertEquals(1, f.log.revisions.size)
    }

    @Test fun `undo restores the film exactly, and undoing the undo brings the change back`() {
        val f = tmp.film(); val start = f.log.head.film
        val red = f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
        val u = f.undo(red.revision.id, "u1", "user").done()
        assertEquals(start, u.revision.film); assertEquals("#FFFFFF", titleColor(f.log.document))
        val again = f.undo(u.revision.id, "u2", "user").done()
        assertEquals(red.revision.film, again.revision.film)
        assertEquals(4, f.log.revisions.size, "history only grows")
    }

    @Test fun `undoing an older revision also takes back everything after it`() {
        val f = tmp.film(); val start = f.log.head.film
        val a = f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
        f.edit(f.log.head.id, "r2", "user", "Shorter", ops("""[{"op":"trim","id":"name","start":12,"end":40},{"op":"remove","id":"bye"}]""")).done()
        f.edit(f.log.head.id, "r3", "user", "Bigger", ops("""[{"op":"patch","media":"title","props":{"size":120}}]""")).done()
        val all = f.log.head
        val u = f.undo(a.revision.id, "u1", "user").done()
        assertEquals(start, u.revision.film)
        assertEquals(all.film, f.undo(u.revision.id, "u2", "user").done().revision.film)
    }

    @Test fun `undo is repeat-safe and knows its limits`() {
        val f = tmp.film(); val first = f.log.head
        val r = f.edit(first.id, "r1", "user", "Red", RED).done()
        f.undo(r.revision.id, "u1", "user").done()
        assertTrue(f.undo(r.revision.id, "u1", "user").done().repeated)
        assertIs<EditResult.Refused>(f.undo(first.id, "u2", "user"))
        assertIs<EditResult.Refused>(f.undo(Ids.new(), "u3", "user"))
    }

    @Test fun `every earlier version can still be read`() {
        val f = tmp.film(); val first = f.log.head
        val r = f.edit(first.id, "r1", "user", "Red", RED).done()
        f.edit(f.log.head.id, "r2", "user", "Drop the end", ops("""[{"op":"remove","id":"bye"}]""")).done()
        assertEquals("#FFFFFF", titleColor(f.log.documentAt(first.id)!!))
        assertEquals("#D62828", titleColor(f.log.documentAt(r.revision.id)!!))
        assertNull(f.log.documentAt(Ids.new()))
    }

    @Test fun `editors can't send a guard or an empty edit`() {
        val f = tmp.film()
        assertIs<EditResult.Refused>(f.edit(f.log.head.id, "r1", "ai:x", "x", ops("""[{"op":"guard","revision":"${f.log.head.film}"}]""")))
        assertIs<EditResult.Refused>(f.edit(f.log.head.id, "r2", "ai:x", "x", ops("[]")))
    }

    // An edit cut off by a crash, at each point where that can happen.

    private fun crashed(cut: (dir: File, before: String, after: String, log: String) -> Unit): Pair<Film, String> {
        val f = tmp.film(); val p = File(f.dir, "project.json"); val before = p.readText()
        f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
        cut(f.dir, before, p.readText(), File(f.dir, "revisions.jsonl").readText())
        return tmp.store().open(f.project.id) to f.log.head.id
    }

    @Test fun `stopped after writing the new film but before the log`() {
        val (f, _) = crashed { d, before, after, log -> File(d, "project.json").writeText(before); File(d, "project.json.next").writeText(after); File(d, "revisions.jsonl").writeText(log.lines()[0] + "\n") }
        assertEquals("#FFFFFF", titleColor(f.log.document)); assertEquals(1, f.log.revisions.size)
        assertEquals(f.log.head.id, f.project.headRevision)
        f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
    }

    @Test fun `stopped in the middle of the log line`() {
        val (f, _) = crashed { d, before, after, log -> File(d, "project.json").writeText(before); File(d, "project.json.next").writeText(after); File(d, "revisions.jsonl").writeText(log.dropLast(40)) }
        assertEquals(1, f.log.revisions.size)
        f.edit(f.log.head.id, "r1", "user", "Red", RED).done()
        assertEquals(2, tmp.store().open(f.project.id).log.revisions.size, "the cut-off line must not spoil the next one")
    }

    @Test fun `stopped after the log line but before the new film was in place`() {
        val (f, head) = crashed { d, before, after, _ -> File(d, "project.json").writeText(before); File(d, "project.json.next").writeText(after) }
        assertEquals(head, f.log.head.id); assertEquals("#D62828", titleColor(f.log.document))
    }

    @Test fun `a film changed behind the studio's back is reported, not guessed at`() {
        assertFailsWith<DamagedFilm> { crashed { d, before, _, _ -> File(d, "project.json").writeText(before.replace("Hello", "Bye")) } }
    }

    @Test fun `new IDs are valid and sort by time`() {
        val a = Ids.new(1_000); val b = Ids.new(2_000)
        assertTrue(Ids.valid(a) && Ids.valid(b) && a < b && Ids.valid(Ids.new()))
    }
}
