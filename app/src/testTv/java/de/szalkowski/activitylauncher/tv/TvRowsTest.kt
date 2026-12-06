package de.szalkowski.activitylauncher.tv

import de.szalkowski.activitylauncher.domain.model.ActivityName
import de.szalkowski.activitylauncher.domain.model.MyPackageInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class TvRowsTest {
    @Test
    fun defaultActivityAppearsOnceEvenWhenItAlsoMatchesSearch() {
        val main = ActivityName("Main", ".Main", "tv.example.Main", false, null)
        val secondary = main.copy(shortCls = ".Other", fullCls = "tv.example.Other")
        val app = MyPackageInfo(1, "tv.example", "Example", "", main, listOf(secondary, main), null)
        assertEquals(listOf(main, secondary), app.browserActivities())
        assertEquals(listOf(secondary), app.copy(defaultActivityName = null, activityNames = listOf(secondary)).browserActivities())
    }
}
