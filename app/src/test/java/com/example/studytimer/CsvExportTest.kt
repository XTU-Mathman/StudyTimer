package com.example.studytimer

import org.junit.Assert.*
import org.junit.Test

class CsvExportTest {
    @Test fun quotesCommasAndFormulaLikeSubjects() {
        val out = CsvExport.create(listOf(TimerRecord("math, stats", "=FORMULA()", "2026-06-08", 90L)))
        assertTrue(out.startsWith("\uFEFFdate,"))
        assertTrue(out.contains("\"math, stats\""))
        assertTrue(out.contains("\"'=FORMULA()\""))
        assertTrue(out.contains(",90,1.50"))
    }
}
