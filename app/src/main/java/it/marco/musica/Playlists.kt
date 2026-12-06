package it.marco.musica

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.util.TypedValue
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Una playlist interna: tiene solo il riferimento ai video di YouTube, nessun file scaricato. */
class Playlist(val id: Long, var name: String, val items: MutableList<YtVideo> = mutableListOf())

object Playlists {

    private var cache: MutableList<Playlist>? = null

    private fun file(ctx: Context) = File(ctx.filesDir, "playlist.json")

    fun all(ctx: Context): MutableList<Playlist> {
        cache?.let { return it }
        val out = mutableListOf<Playlist>()
        try {
            val f = file(ctx)
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val p = Playlist(o.getLong("id"), o.optString("name"))
                    val its = o.optJSONArray("items") ?: JSONArray()
                    for (j in 0 until its.length()) {
                        val v = its.getJSONObject(j)
                        p.items.add(YtVideo(v.getString("id"), v.optString("t"), v.optString("c"), v.optString("th"), v.optString("d")))
                    }
                    out.add(p)
                }
            }
        } catch (e: Exception) { }
        cache = out
        return out
    }

    fun save(ctx: Context) {
        val arr = JSONArray()
        all(ctx).forEach { p ->
            val its = JSONArray()
            p.items.forEach { v ->
                its.put(JSONObject().apply { put("id", v.id); put("t", v.title); put("c", v.channel); put("th", v.thumb); put("d", v.duration) })
            }
            arr.put(JSONObject().apply { put("id", p.id); put("name", p.name); put("items", its) })
        }
        try { file(ctx).writeText(arr.toString()) } catch (e: Exception) { }
    }

    fun byId(ctx: Context, id: Long?) = all(ctx).firstOrNull { it.id == id }

    fun contains(ctx: Context, videoId: String) = all(ctx).any { p -> p.items.any { it.id == videoId } }

    fun create(ctx: Context, name: String): Playlist {
        val p = Playlist(System.currentTimeMillis(), name)
        all(ctx).add(p)
        save(ctx)
        return p
    }

    /** Aggiunge il video se manca, lo toglie se c'è. Restituisce true se ora è nella playlist. */
    fun toggle(ctx: Context, p: Playlist, v: YtVideo): Boolean {
        val i = p.items.indexOfFirst { it.id == v.id }
        val added = if (i >= 0) { p.items.removeAt(i); false } else { p.items.add(v.copy(views = "")); true }
        save(ctx)
        return added
    }

    fun delete(ctx: Context, p: Playlist) {
        all(ctx).remove(p)
        save(ctx)
    }

    fun minutes(p: Playlist): Int {
        var s = 0
        p.items.forEach { v ->
            val parts = v.duration.split(":").mapNotNull { it.toIntOrNull() }
            s += parts.fold(0) { acc, x -> acc * 60 + x }
        }
        return (s + 30) / 60
    }

    fun summary(p: Playlist): String {
        val n = p.items.size
        val head = if (n == 1) "1 video" else "$n video"
        val m = minutes(p)
        return if (n > 0 && m > 0) "$head · $m min" else head
    }

    private fun theme(dark: Boolean) =
        if (dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert

    /** Finestra per mettere o togliere un video dalle playlist, o crearne una nuova. */
    fun pick(a: Activity, v: YtVideo, dark: Boolean, onChange: () -> Unit) {
        val list = all(a)
        val createNew = {
            askName(a, dark, "Nuova playlist", "", "Crea") { n ->
                val p = create(a, n)
                toggle(a, p, v)
                Toast.makeText(a, "Creata «$n» con questo video", Toast.LENGTH_SHORT).show()
                onChange()
            }
        }
        if (list.isEmpty()) { createNew(); return }
        val names = list.map { "${it.name}  ·  ${it.items.size}" }.toTypedArray()
        val checked = list.map { p -> p.items.any { it.id == v.id } }.toBooleanArray()
        AlertDialog.Builder(a, theme(dark))
            .setTitle("Aggiungi a playlist")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                val p = list[which]
                val has = p.items.any { it.id == v.id }
                if (isChecked != has) toggle(a, p, v)
                onChange()
            }
            .setPositiveButton("Fatto", null)
            .setNeutralButton("Nuova playlist") { _, _ -> createNew() }
            .show()
    }

    fun askName(a: Activity, dark: Boolean, title: String, init: String, ok: String, cb: (String) -> Unit) {
        val px = { x: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, x.toFloat(), a.resources.displayMetrics).toInt() }
        val et = EditText(a).apply {
            setText(init); setSelection(init.length); setSingleLine(); hint = "Nome della playlist"
            filters = arrayOf(InputFilter.LengthFilter(40))
        }
        val box = FrameLayout(a).apply { setPadding(px(22), px(8), px(22), 0); addView(et) }
        val d = AlertDialog.Builder(a, theme(dark))
            .setTitle(title).setView(box)
            .setPositiveButton(ok, null).setNegativeButton("Annulla", null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = et.text.toString().trim()
                if (n.isEmpty()) et.error = "Scrivi un nome" else { d.dismiss(); cb(n) }
            }
            et.requestFocus()
        }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show()
    }

    fun confirmDelete(a: Activity, dark: Boolean, p: Playlist, done: () -> Unit) {
        AlertDialog.Builder(a, theme(dark))
            .setTitle("Eliminare «${p.name}»?")
            .setMessage("I video restano su YouTube: si cancella solo la playlist.")
            .setPositiveButton("Elimina") { _, _ -> delete(a, p); done() }
            .setNegativeButton("Annulla", null)
            .show()
    }
}
