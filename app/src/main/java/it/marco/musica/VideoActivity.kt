package it.marco.musica

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Guarda un video di YouTube con il lettore ufficiale (IFrame Player).
 * Con una playlist, finito un video parte da solo il successivo.
 */
class VideoActivity : Activity() {

    private var web: WebView? = null
    private var fullView: View? = null
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private lateinit var root: FrameLayout
    private lateinit var s: Skin
    private val handler = Handler(Looper.getMainLooper())

    private var videos: List<YtVideo> = emptyList()
    private var idx = 0
    private var plName: String? = null
    private var shuffle = false

    private lateinit var titleView: TextView
    private lateinit var channelView: TextView
    private lateinit var ctxView: TextView
    private lateinit var nextView: TextView
    private lateinit var errView: TextView
    private lateinit var navRow: View
    private lateinit var addBtn: TextView

    private fun dp(x: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, x.toFloat(), resources.displayMetrics).toInt()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ids = intent.getStringArrayListExtra("ids") ?: intent.getStringExtra("id")?.let { arrayListOf(it) }
        if (ids.isNullOrEmpty()) { finish(); return }
        val titles = intent.getStringArrayListExtra("titles") ?: arrayListOf(intent.getStringExtra("title") ?: "")
        val channels = intent.getStringArrayListExtra("channels") ?: arrayListOf(intent.getStringExtra("channel") ?: "")
        val thumbs = intent.getStringArrayListExtra("thumbs") ?: arrayListOf(intent.getStringExtra("thumb") ?: "")
        val durs = intent.getStringArrayListExtra("durs") ?: arrayListOf(intent.getStringExtra("dur") ?: "")
        videos = ids.indices.map { i ->
            YtVideo(ids[i], titles.getOrElse(i) { "" }, channels.getOrElse(i) { "" }, thumbs.getOrElse(i) { "" }, durs.getOrElse(i) { "" })
        }
        idx = intent.getIntExtra("pos", 0).coerceIn(0, videos.size - 1)
        plName = intent.getStringExtra("plName")
        shuffle = intent.getBooleanExtra("shuffle", false)

        s = Skins.byId(intent.getStringExtra("skin"))
        val display = Skins.typeface(this, s)
        window.statusBarColor = s.ground
        window.navigationBarColor = s.ground

        root = FrameLayout(this).apply { setBackgroundColor(s.ground); fitsSystemWindows = true }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(24))
        }

        // barra in alto
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56))
        }
        top.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_down); setColorFilter(s.text)
            background = null; contentDescription = getString(R.string.close)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener { finish() }
        })
        top.addView(TextView(this).apply {
            text = if (plName != null) "Playlist" else "Da YouTube"
            textSize = 13f; setTextColor(s.muted); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)) })
        col.addView(top)

        // lettore 16:9
        val w = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(0xFF000000.toInt())
            addJavascriptInterface(Bridge(), "Mv")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    openExternal(req.url)
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    fullView = view; fullCallback = callback
                    root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                override fun onHideCustomView() {
                    fullView?.let { root.removeView(it) }
                    fullView = null
                    fullCallback?.onCustomViewHidden()
                }
            }
        }
        web = w
        val width = resources.displayMetrics.widthPixels - dp(32)
        col.addView(FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(0xFF000000.toInt()); cornerRadius = dp(12).toFloat() }
            clipToOutline = true
            addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, width * 9 / 16)
        })

        errView = TextView(this).apply {
            textSize = 13f; setTextColor(s.accent); visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
        }
        col.addView(errView)
        titleView = TextView(this).apply {
            textSize = 20f; setTextColor(s.text); typeface = display
            setPadding(0, dp(16), 0, dp(2))
        }
        col.addView(titleView)
        channelView = TextView(this).apply { textSize = 14f; setTextColor(s.muted) }
        col.addView(channelView)

        // posizione nella playlist
        ctxView = TextView(this).apply {
            textSize = 13f; setTextColor(s.accent); setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(14), 0, 0)
        }
        nextView = TextView(this).apply { textSize = 13f; setTextColor(s.faint); setPadding(0, dp(4), 0, 0); maxLines = 1 }
        col.addView(ctxView)
        col.addView(nextView)

        fun pill(label: String, primary: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
            text = label; textSize = 14f; gravity = Gravity.CENTER
            setTextColor(if (primary) s.primaryInk else s.text)
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(if (primary) s.primary else s.surface); cornerRadius = dp(20).toFloat() }
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginEnd = dp(8) }
            setOnClickListener { onClick() }
        }
        fun row(vararg views: View): View {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            views.forEach { r.addView(it) }
            return HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(0, dp(14), 0, 0)
                addView(r)
            }
        }

        navRow = row(pill("‹ Precedente") { step(-1) }, pill("Successivo ›") { step(1) })
        col.addView(navRow)
        addBtn = pill("Aggiungi a playlist", primary = true) {
            Playlists.pick(this, videos[idx], s.dark) { updateAdd() }
        }
        col.addView(row(addBtn))

        col.addView(TextView(this).apply {
            text = "In una playlist, finito un video parte da solo il successivo. Il video va tenuto aperto: a schermo spento si ferma, è una regola di YouTube. Per ascoltare a schermo spento usa YouTube Music."
            textSize = 13f; setTextColor(s.faint); setLineSpacing(0f, 1.3f)
            setPadding(0, dp(16), 0, 0)
        })
        col.addView(row(
            pill("Apri in YouTube Music") {
                openExternal(Uri.parse("https://music.youtube.com/watch?v=${videos[idx].id}"), "com.google.android.apps.youtube.music")
            },
            pill("Apri in YouTube") {
                openExternal(Uri.parse("https://www.youtube.com/watch?v=${videos[idx].id}"), "com.google.android.youtube")
            }
        ))

        root.addView(ScrollView(this).apply { addView(col) })
        setContentView(root)
        showInfo()

        val first = videos[idx].id.replace(Regex("[^A-Za-z0-9_-]"), "")
        val html = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>html,body{margin:0;height:100%;background:#000}#p{position:absolute;inset:0;width:100%;height:100%}</style></head>
            <body><div id="p"></div>
            <script src="https://www.youtube.com/iframe_api"></script>
            <script>
              var player;
              function onYouTubeIframeAPIReady(){
                player=new YT.Player('p',{videoId:'$first',width:'100%',height:'100%',
                  playerVars:{autoplay:1,playsinline:1,rel:0,modestbranding:1,origin:'https://musicvibes.app'},
                  events:{
                    onReady:function(e){e.target.playVideo();},
                    onStateChange:function(e){ if(e.data===0) Mv.ended(); },
                    onError:function(e){ Mv.error(e.data); }
                  }});
              }
              function load(id){ if(player&&player.loadVideoById){player.loadVideoById(id);} }
            </script></body></html>
        """.trimIndent()
        w.loadDataWithBaseURL("https://musicvibes.app/", html, "text/html", "utf-8", null)
    }

    inner class Bridge {
        @JavascriptInterface
        fun ended() { runOnUiThread { if (videos.size > 1) step(1, auto = true) } }

        @JavascriptInterface
        fun error(code: Int) {
            runOnUiThread {
                val msg = if (code == 101 || code == 150) "Chi ha caricato questo video non permette di vederlo fuori da YouTube."
                else "Questo video non si riesce a riprodurre (errore $code)."
                errView.text = if (videos.size > 1 && idx < videos.size - 1) "$msg Passo al successivo…" else "$msg Usa «Apri in YouTube»."
                errView.visibility = View.VISIBLE
                if (videos.size > 1 && idx < videos.size - 1) handler.postDelayed({ step(1, auto = true) }, 2500)
            }
        }
    }

    private fun showInfo() {
        val v = videos[idx]
        titleView.text = v.title
        channelView.text = v.channel
        val inList = videos.size > 1
        ctxView.visibility = if (inList) View.VISIBLE else View.GONE
        nextView.visibility = if (inList) View.VISIBLE else View.GONE
        navRow.visibility = if (inList) View.VISIBLE else View.GONE
        if (inList) {
            ctxView.text = "Playlist «${plName ?: ""}» · ${idx + 1} di ${videos.size}" + if (shuffle) " · casuale" else ""
            nextView.text = if (idx + 1 < videos.size) "Poi: ${videos[idx + 1].title}" else "Ultimo video della playlist"
        }
        updateAdd()
    }

    private fun updateAdd() {
        addBtn.text = if (Playlists.contains(this, videos[idx].id)) "Nelle playlist ✓ · modifica" else "Aggiungi a playlist"
    }

    private fun step(d: Int, auto: Boolean = false) {
        val n = idx + d
        if (n < 0 || n >= videos.size) {
            if (!auto || d > 0) Toast.makeText(this, if (d > 0) "Fine della playlist." else "È il primo video.", Toast.LENGTH_SHORT).show()
            return
        }
        handler.removeCallbacksAndMessages(null)
        idx = n
        errView.visibility = View.GONE
        showInfo()
        val id = videos[idx].id.replace(Regex("[^A-Za-z0-9_-]"), "")
        web?.evaluateJavascript("load('$id')", null)
    }

    private fun openExternal(uri: Uri, pkg: String? = null) {
        val tries = listOfNotNull(
            pkg?.let { Intent(Intent.ACTION_VIEW, uri).setPackage(it) },
            Intent(Intent.ACTION_VIEW, uri)
        )
        for (i in tries) {
            try {
                startActivity(i)
                web?.onPause()
                return
            } catch (e: ActivityNotFoundException) { }
        }
    }

    override fun onPause() {
        super.onPause()
        web?.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (fullView != null) web?.webChromeClient?.onHideCustomView() else super.onBackPressed()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        web?.apply { loadUrl("about:blank"); destroy() }
        web = null
        super.onDestroy()
    }
}
