package com.nxg.openclawproot.assistant

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * The files the language model learns from its own user with. They stay in the private folder of the
 * app. The layer that came with the app is never changed: what the night made of it lies beside it,
 * and is dropped when the app brings a newer one or when the user takes a lesson back.
 */
object Mine {
    private const val PARTS = "mantik"

    private fun folder(context: Context) = File(context.filesDir, PARTS).apply { mkdirs() }
    fun list(context: Context) = File(folder(context), "hafiza.txt")
    fun numbers(context: Context) = File(folder(context), "hafiza.bin")
    fun night(context: Context) = File(folder(context), "kendi.bin")
    private fun stamp(context: Context) = File(folder(context), "kendi.surum")
    fun version(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()

    /** A file of the app that the program has to read as a real file. Copied once after every update. */
    @Synchronized
    fun asset(context: Context, name: String): File {
        val stamp = stamp(context)
        val now = version(context)
        if (!stamp.exists() || stamp.readText() != now) {
            // Numbers made with another layer do not fit any more.
            night(context).delete(); numbers(context).delete()
            for (old in context.assets.list(PARTS).orEmpty()) File(folder(context), old).delete()
            stamp.writeText(now)
        }
        val file = File(folder(context), name)
        if (!file.exists()) {
            val part = File(folder(context), "$name.yarim")
            context.assets.open("$PARTS/$name").use { from -> part.outputStream().use { from.copyTo(it) } }
            if (!part.renameTo(file)) throw IOException("cannot write $name")
        }
        return file
    }

    /** What the night has learned, or what came with the app. */
    fun layer(context: Context): File = asset(context, "katman.bin").let { own -> night(context).takeIf { it.exists() } ?: own }

    /** The trained layer has its own words for every job. The same steps are the same job. */
    private var jobs: Map<LocalTask, String>? = null
    @Synchronized
    private fun jobs(context: Context) = jobs ?: jobs(context.assets.open("$PARTS/isler.txt").bufferedReader().use { it.readLines() }).also { jobs = it }
    /** One name for everything that does the same: "ışığı yak" and "feneri aç". */
    fun name(context: Context, step: LocalTask): String? = jobs(context)[step]

    fun jobs(lines: List<String>): Map<LocalTask, String> = lines.filter { "|" in it }.map { it.substringAfter("|") }.filter { it.isNotBlank() }
        .mapNotNull { words -> Brain.steps(words).singleOrNull()?.let { it to words } }.toMap()

    /** One line for every lesson: the sentence, what the user wants, and how the layer calls that. */
    fun lines(lessons: List<Brain.Lesson>, jobs: Map<LocalTask, String>): List<String> = lessons.mapNotNull { l ->
        val steps = Brain.steps(l.means)
        val said = Reason.clean(l.said)
        if (steps.isEmpty() || said.isEmpty()) null
        else "$said\t${flat(l.means)}\t${flat(steps.singleOrNull()?.let(jobs::get) ?: l.means)}"
    }.distinctBy { it.substringBefore('\t') }

    private fun flat(s: String) = s.replace(Regex("\\s+"), " ").trim()

    fun write(context: Context, brain: Brain) {
        asset(context, "katman.bin")
        val text = lines(brain.all(), jobs(context)).joinToString("") { it + "\n" }
        if (!list(context).exists() || list(context).readText() != text) list(context).writeText(text)
    }

    /** Something was taken back, so nothing that was made of it may stay. */
    fun unlearn(context: Context) { night(context).delete(); Reason.release(); Reason.learned(context) }
}
