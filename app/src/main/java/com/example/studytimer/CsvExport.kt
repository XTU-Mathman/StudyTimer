package com.example.studytimer

/** Spreadsheet-safe portable CSV, with UTF-8 BOM for common desktop tools. */
object CsvExport {
    private fun field(value: String): String {
        val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    fun create(records: List<TimerRecord>) = buildString {
        append('\uFEFF')
        append("date,subject_group,subject,duration_seconds,duration_minutes\r\n")
        for (r in records) {
            append(field(r.date)); append(',')
            append(field(r.subjectGroup)); append(',')
            append(field(r.subject)); append(',')
            append(r.durationSeconds); append(',')
            append(String.format(java.util.Locale.ROOT, "%.2f", r.durationSeconds / 60.0))
            append("\r\n")
        }
    }
}
