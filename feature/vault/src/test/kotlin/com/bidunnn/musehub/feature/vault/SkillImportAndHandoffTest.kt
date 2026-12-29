package com.bidunnn.musehub.feature.vault

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.SkillFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillImportAndHandoffTest {

    @Test fun importsMarkdownAndStripsSecretsFromTeamJson() {
        val md = (SkillImportParser.parseFile("PR Reviewer.md", "# Code Review Guide\nCheck diffs and tests.") as AppResult.Success).value
        assertEquals(1, md.size)
        assertEquals("Code Review Guide", md[0].title)
        assertEquals("/code-review-guide", md[0].slashCommand)
        assertEquals(SkillFormat.MD, md[0].format)

        val json = """{"items":[{"title":"Tokyo Tone","slashCommand":"JP Launch","body":"Use polite phrasing. hatch_sess=TOPSECRET","secret":"never-keep"}]}"""
        val imported = (SkillImportParser.parseFile("team_skills.json", json) as AppResult.Success).value
        assertEquals(1, imported.size)
        assertEquals("/jp-launch", imported[0].slashCommand)
        assertFalse(imported[0].body.contains("TOPSECRET"))
        assertFalse(imported[0].body.contains("never-keep"))
        assertTrue(SkillImportParser.parseFile("empty.md", "   ") is AppResult.Failure)
    }

    @Test fun suggestsBestHandoffTargetAndTrimsDraft() {
        fun acc(id: String, name: String, pct: Int?, sleep: Boolean = false) =
            AccountEntity(id = id, displayName = name, profileKey = "mh_$id", quotaWeeklyPercent = pct, isSleeping = sleep, createdAtMs = 0L)

        val low = acc("a1", "Research", 17)
        val sleepy = acc("a2", "Archive", 99, sleep = true)
        val mid = acc("a3", "Client", 55)
        val best = acc("a4", "Writing", 91)
        val pick = HandoffAdvisor.suggestBestTarget(low, listOf(low, sleepy, mid, best))
        assertNotNull(pick)
        assertEquals("a4", pick!!.id)

        assertNull(HandoffAdvisor.suggestBestTarget(mid, listOf(low, mid, best)))

        val draft = HandoffAdvisor.buildDraft(low, best, "Long context sentence one two three four five six seven eight nine ten", maxChars = 40)
        assertTrue(draft.contains("Research"))
        assertTrue(draft.length <= 140)
    }
}
