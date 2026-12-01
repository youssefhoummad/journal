package com.youssef.yawmiyat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.location.LocationManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.inputmethod.InputMethodManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditorActivity : BaseActivity() {

    internal lateinit var note: Note
    internal lateinit var blocksContainer: LinearLayout
    private lateinit var editTitle: EditText
    private lateinit var metaChars: TextView
    private lateinit var metaDate: TextView
    private lateinit var recordingBar: TextView
    private lateinit var saveStatus: TextView
    private val moodViews = mutableListOf<TextView>()
    private var saveRunnable: Runnable? = null
    private var waitingLocation = false
    private var locListener: android.location.LocationListener? = null

    private val MENU_IMAGE_DELETE = 100
    private val undoMgr = UndoManager()
    private val renderer by lazy { BlockRenderer(this) }
    internal var restoring = false
    private val handler = Handler(Looper.getMainLooper())
    private var snapshotRunnable: Runnable? = null

    internal var focusedText: Pair<EditText, Block.Text>? = null
    internal var focusedList: Triple<EditText, Block.Checklist, Int>? = null
    internal var pendingFocusBlock = -1
    internal var pendingFocusItem = -1 // -2 means the text block itself
    internal var pendingSel = -1
    private var lastEnterAt = 0L
    private var lastAppearanceKey =""
    private val audio by lazy { AudioController(this) }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val name = withContext(Dispatchers.IO) { MediaFiles.import(this@EditorActivity, uri) }
                if (name != null && ::note.isInitialized) {
                    snapshotNow()
                    addToAlbum(listOf(name))
                    updateMeta()
                    scheduleSnapshot()
                }
            }
        }
    }

    /** Photos always live in the album under the title, never inline. */
    private fun addToAlbum(names: List<String>) {
        var album = note.blocks.filterIsInstance<Block.Album>().firstOrNull()
        if (album == null) { album = Block.Album(); note.blocks.add(0, album) }
        album.paths.addAll(names)
        rebuildBlocks()
    }

    /** Audio goes right under the album, after any audio already there. */
    private fun addAudioUnderAlbum(b: Block.Audio) {
        var ai = note.blocks.indexOfFirst { it is Block.Album }
        if (ai < 0) { note.blocks.add(0, Block.Album()); ai = 0 }
        var i = ai + 1
        while (i < note.blocks.size) {
            val x = note.blocks[i]
            val blankBeforeAudio = x is Block.Text && x.text.isBlank() &&
                i + 1 < note.blocks.size && note.blocks[i + 1] is Block.Audio
            if (x is Block.Audio || blankBeforeAudio) i++ else break
        }
        note.blocks.add(i, b)
        rebuildBlocks()
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else Toast.makeText(this, R.string.mic_permission, Toast.LENGTH_LONG).show()
    }

    private val exportTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && ::note.isInitialized) {
            lifecycleScope.launch {
                val snapshot = note.copy(blocks = Note.parseBlocks(note.blocksJson()))
                val ok = withContext(Dispatchers.IO) { Markdown.export(this@EditorActivity, listOf(snapshot), uri) }
                Toast.makeText(this@EditorActivity, if (ok) R.string.export_done else R.string.cancel, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(MaxWidthFrame.wrap(this, layoutInflater.inflate(R.layout.activity_editor, null), R.dimen.editor_max_w))

        blocksContainer = findViewById(R.id.blocksContainer)
        editTitle = findViewById(R.id.editTitle)
        editTitle.highlightColor = Accent.highlight(this)
        metaChars = findViewById(R.id.metaChars)
        metaDate = findViewById(R.id.metaDate)
        recordingBar = findViewById(R.id.recordingBar)

        // after process death the original intent comes back without the id a new entry
        // got on its first save: the saved state carries it, so the same entry reopens
        val id = intent.getLongExtra("note_id", 0L).takeIf { it != 0L }
            ?: savedInstanceState?.getLong("note_id", 0L) ?: 0L
        val restored = savedInstanceState != null
        lifecycleScope.launch {
            // same single thread as the saves: a save from before a rotation has landed by now
            val loaded = withContext(NoteSaver.executor.asCoroutineDispatcher()) {
                if (id != 0L) Db.get(this@EditorActivity).noteById(id) else null
            }
            note = loaded ?: Note()
            if (loaded == null) {
                val ed = intent.getLongExtra("entry_date", 0L)
                if (ed > 0L) note.entryDate = ed
            }
            if (note.blocks.size > 1) {
                val lastIdx = note.blocks.size - 1
                note.blocks = note.blocks.filterIndexed { i, b ->
                    !(b is Block.Text && b.text.isBlank() && i != lastIdx)
                }.toMutableList()
            }
            if (note.blocks.isEmpty()) note.blocks.add(Block.Text(""))
            // the album always sits directly under the title
            if (note.blocks.firstOrNull() !is Block.Album) note.blocks.add(0, Block.Album())
            restoring = true
            editTitle.textSize = FontScale.cardTitle(this@EditorActivity) + 2f
            editTitle.typeface = FontScale.typeface(this@EditorActivity) ?: Typeface.DEFAULT
            editTitle.setText(note.title)
            rebuildBlocks()
            restoring = false
            undoMgr.push(currentSnap())
            updateMeta()
            refreshMoodLoc()
            // a freshly created note/task drops straight into typing:
            // cursor in the body (or first item) with the keyboard open
            if (!restored && intent.getBooleanExtra("is_new", false)) {
                blocksContainer.postDelayed({ focusBody() }, 200)
            }
        }

        // focus in the title: no body block is the toolbar target any more
        editTitle.setOnFocusChangeListener { _, has -> if (has) { focusedText = null; focusedList = null } }

        editTitle.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                // rotation / process restore can refire this before the note loads
                if (restoring || !::note.isInitialized) return
                note.title = s?.toString() ?: ""
                updateMeta()
                scheduleSnapshot()
            }
        })

        editTitle.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_NEXT ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                actionId == android.view.inputmethod.EditorInfo.IME_NULL) {
                focusBody(); true
            } else false
        }
        editTitle.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                focusBody()
                true
            } else false
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { saveAndFinish() }
        findViewById<ImageButton>(R.id.btnDone).setOnClickListener { saveAndFinish() }
        findViewById<ImageButton>(R.id.btnUndo).setOnClickListener { undo() }
        findViewById<ImageButton>(R.id.btnRedo).setOnClickListener { redo() }
        findViewById<ImageButton>(R.id.btnMore).setOnClickListener { showOverflow(it) }
        saveStatus = findViewById(R.id.saveStatus)
        metaDate.setOnClickListener { editEntryDate() }
        wireMoodLoc()

        findViewById<ImageButton>(R.id.toolText).setOnClickListener { showHeadingMenu(it) }
        findViewById<ImageButton>(R.id.toolList).setOnClickListener { showListMenu(it) }
        findViewById<ImageButton>(R.id.toolStyle).setOnClickListener { showInlineMenu(it) }
        findViewById<ImageButton>(R.id.toolQuote).setOnClickListener { toggleQuote() }
        findViewById<ImageButton>(R.id.toolDraw).setOnClickListener {
            showLocationDialog()
        }
        findViewById<ImageButton>(R.id.toolAttach).setOnClickListener { showAttachSheet() }
        recordingBar.setOnClickListener { stopRecording() }
    }

    // ---------- blocks UI ----------

    private fun ensureTrailingText() {
        // an empty text line always follows an image or audio block, so typing
        // can continue below it
        var i = 0
        while (i < note.blocks.size) {
            val b = note.blocks[i]
            if ((b is Block.Image || b is Block.Audio) &&
                (i == note.blocks.size - 1 || note.blocks[i + 1] !is Block.Text)) {
                note.blocks.add(i + 1, Block.Text(""))
            }
            i++
        }
        if (note.blocks.isEmpty() || note.blocks.last() !is Block.Text) {
            note.blocks.add(Block.Text(""))
        }
    }

    // ---------- paste ----------

    /** Paste into a text block: images from the clipboard are imported as image
     *  blocks; markdown-looking text is converted to formatted text/blocks.
     *  Returns true when the clipboard was handled. */
    /** Imports a clipboard/IME image URI as an image block. */
    internal fun handlePasteImage(uri: android.net.Uri): Boolean {
        val type = try { contentResolver.getType(uri) } catch (_: Exception) { null } ?: return false
        if (!type.startsWith("image/")) return false
        val name = MediaFiles.import(this, uri) ?: return false
        snapshotNow()
        // paste goes where the cursor is, not at the end of the note
        addToAlbum(listOf(name))
        updateMeta()
        scheduleSnapshot()
        return true
    }

    /** [committed]: the text the IME is about to insert (keyboard paste), or
     *  null when the call comes from the context-menu paste action. */
    internal fun handlePaste(et: EditText, b: Block.Text, committed: String?): Boolean {
        // Keyboard/IME commit path: NEVER touch the clipboard. Android 12+
        // shows a "pasted from the clipboard" toast on every read, and IMEs
        // fire multi-char commits for suggestions and glide typing, not just
        // pastes - that read was the toast he saw on opening a note. Only a
        // multi-line markdown-looking commit counts as a paste here (a
        // single-line keyboard-chip paste now inserts raw, by design).
        // The context-menu path below is the explicit paste: reading is fine.
        val text: String
        if (committed != null) {
            if (!committed.contains('\n')) return false
            text = committed
        } else {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = cm.primaryClip
            val item = if (clip != null && clip.itemCount > 0) clip.getItemAt(0) else null
            // clipboard image (context-menu path)
            item?.uri?.let { if (handlePasteImage(it)) return true }
            text = try { item?.coerceToText(this)?.toString() } catch (_: Exception) { null } ?: return false
        }
        if (!Markdown.looksLikeMarkdown(text)) return false
        val blocks = Markdown.parseForPaste(text)
        if (blocks.isEmpty()) return false
        snapshotNow()
        val singlePlain = blocks.size == 1 && blocks[0] is Block.Text &&
            !BlockOps.isStyled(blocks[0] as Block.Text)
        if (singlePlain) {
            // a single plain paragraph pastes inline, replacing any selection
            val tb = blocks[0] as Block.Text
            val spanned = renderer.buildStyled(tb)
            val a = minOf(et.selectionStart, et.selectionEnd).coerceIn(0, et.text.length)
            val z = maxOf(et.selectionStart, et.selectionEnd).coerceIn(0, et.text.length)
            et.text.replace(a, z, spanned)
            et.setSelection((a + spanned.length).coerceAtMost(et.text.length))
        } else {
            insertBlocksAtCursor(et, b, blocks)
        }
        updateMeta()
        scheduleSnapshot()
        return true
    }

    /** Splits the focused text block at the cursor and inserts several parsed
     *  blocks there (same split logic as insertBlock, generalized). */
    private fun insertBlocksAtCursor(et: EditText, block: Block.Text, newBlocks: List<Block>) {
        val bi = note.blocks.indexOf(block)
        if (bi < 0) {
            newBlocks.forEach { insertBlock(it) }
            return
        }
        val text = et.text.toString()
        val selA = minOf(et.selectionStart, et.selectionEnd).coerceIn(0, text.length)
        val selZ = maxOf(et.selectionStart, et.selectionEnd).coerceIn(0, text.length)
        val (beforeEnd, afterStart) = InlineStyles.splitEdges(text, selA, selZ)
        val mk = { t: String, a: Int, z: Int -> Block.Text(t, block.heading, block.bold, block.italic, block.strike, InlineStyles.slice(block.spans, a, z), block.quote) }
        val before = mk(text.substring(0, beforeEnd), 0, beforeEnd)
        val after = mk(text.substring(afterStart), afterStart, text.length)
        note.blocks.removeAt(bi)
        var at = bi
        if (before.text.isNotEmpty()) note.blocks.add(at++, before)
        newBlocks.forEach { note.blocks.add(at++, it) }
        val lastNew = at - 1
        if (after.text.isNotEmpty()) note.blocks.add(at, after)
        val lastBlock = newBlocks.last()
        when {
            lastBlock is Block.Text -> {
                pendingFocusBlock = lastNew
                pendingFocusItem = -2
                pendingSel = lastBlock.text.length
            }
            after.text.isNotEmpty() -> {
                pendingFocusBlock = at
                pendingFocusItem = -2
                pendingSel = 0
            }
        }
        rebuildBlocks()
    }

    /** Content signature of a block view: views whose signature is unchanged are
     *  reused as-is (no re-inflate, no image re-decode, no focus/scroll loss).
     *  Includes the first/last position flags that affect layout and hints. */
    private fun blockSig(index: Int, b: Block): String {
        val first = if (index == 0) "1" else "0"
        val last = if (index == note.blocks.size - 1) "1" else "0"
        return when (b) {
            is Block.Text -> "T$first$last|${FontScale.appearanceKey(this)}|${b.text}|${b.heading}|${b.bold}|${b.italic}|${b.strike}|${b.quote}|${b.spans}"
            is Block.Checklist -> "C$first$last|${b.kind}|" + b.items.joinToString(";") { "${it.text}=${it.done}" }
            is Block.Image -> "I$first$last|${b.path}|${b.drawing}|${b.size}"
            is Block.Audio -> "A$first$last|${b.path}|${b.durationMs}"
            is Block.Album -> "L$first$last|${b.paths.joinToString(",")}"
        }
    }

    internal fun rebuildBlocks() {
        ensureTrailingText()
        val box = blocksContainer
        val desired = note.blocks
        // A view is only reusable for the SAME block object: watchers and paste
        // callbacks capture the block at view-creation time, so reusing a view
        // for a different (equal-content) object made edits and toggles land on
        // an orphan that is no longer in note.blocks (the "sometimes the toggle
        // does nothing" bug). Key views by signature AND object identity.
        fun key(sig: String, b: Any?) = "$sig#${System.identityHashCode(b)}"
        var vi = 0
        desired.forEachIndexed { bi, b ->
            val sig = blockSig(bi, b)
            val existing = if (vi < box.childCount) box.getChildAt(vi) else null
            if (existing != null && existing.tag == sig && existing.getTag(R.id.tag_block) === b) {
                // unchanged block: keep its view exactly where it is
                vi++
                return@forEachIndexed
            }
            val later = HashSet<String>()
            for (j in bi + 1 until desired.size) later.add(key(blockSig(j, desired[j]), desired[j]))
            val v = renderer.makeBlockView(bi, b)
            v.tag = sig
            v.setTag(R.id.tag_block, b)
            val existingKey = existing?.let { key(it.tag as? String ?: "", it.getTag(R.id.tag_block)) }
            if (existing != null && existingKey !in later) {
                // stale view (removed or changed block): replace it in place
                box.removeViewAt(vi)
            }
            // otherwise the existing view belongs to a later block: insert before it
            box.addView(v, vi)
            vi++
        }
        while (box.childCount > desired.size) box.removeViewAt(box.childCount - 1)
        applyPendingFocus()
    }

    private fun focusBody() {
        var idx = note.blocks.indexOfFirst { it is Block.Text }
        if (idx == -1) {
            note.blocks.add(0, Block.Text(""))
            idx = 0
        }
        pendingFocusBlock = idx
        pendingFocusItem = -2
        rebuildBlocks()
    }

    private fun applyPendingFocus() {
        if (pendingFocusBlock < 0) return
        val v = blocksContainer.getChildAt(pendingFocusBlock)
        val target: EditText? = if (pendingFocusItem == -2) {
            v as? EditText
        } else {
            v?.findViewById<LinearLayout>(R.id.checkItems)
                ?.getChildAt(pendingFocusItem)
                ?.findViewById(R.id.editText)
        }
        pendingFocusBlock = -1
        pendingFocusItem = -1
        target?.let { et ->
            val sel = pendingSel
            pendingSel = -1
            // posted, not synchronous: on real devices, removing the previously
            // focused view schedules focus bookkeeping that can override a
            // requestFocus issued in the same pass; the post lands after it
            et.post {
                et.requestFocus()
                et.setSelection(if (sel in 0..et.text.length) sel else et.text.length)
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val key = FontScale.appearanceKey(this)
        if (lastAppearanceKey.isNotEmpty() && key != lastAppearanceKey) {
            editTitle.textSize = FontScale.cardTitle(this) + 2f
            editTitle.typeface = FontScale.typeface(this) ?: Typeface.DEFAULT
            rebuildBlocks()
        }
        lastAppearanceKey = key
    }

    private fun insertBlock(b: Block) {
        // Reuse the current paragraph: split the focused text block at the
        // cursor and place the block there, without adding blank lines around
        // it. Only ensureTrailingText() may add a trailing text block when the
        // inserted block ends up last.
        val ft = currentTextTarget()
        if (ft != null) {
            val (et, block) = ft
            val bi = note.blocks.indexOf(block)
            if (bi >= 0) {
                val text = et.text.toString()
                val sel = et.selectionStart.coerceIn(0, text.length)
                val (beforeEnd, afterStart) = InlineStyles.splitEdges(text, sel, sel)
                val mk = { t: String, a: Int, z: Int -> Block.Text(t, block.heading, block.bold, block.italic, block.strike, InlineStyles.slice(block.spans, a, z), block.quote) }
                val before = mk(text.substring(0, beforeEnd), 0, beforeEnd)
                val after = mk(text.substring(afterStart), afterStart, text.length)
                note.blocks.removeAt(bi)
                var at = bi
                if (before.text.isNotEmpty()) note.blocks.add(at++, before)
                note.blocks.add(at++, b)
                if (after.text.isNotEmpty()) note.blocks.add(at, after)
                if (before.text.isNotEmpty()) {
                    pendingFocusBlock = bi
                    pendingFocusItem = -2
                    pendingSel = before.text.length
                } else if (after.text.isNotEmpty()) {
                    pendingFocusBlock = bi + 1
                    pendingFocusItem = -2
                    pendingSel = 0
                }
                rebuildBlocks()
                return
            }
        }
        val fl = focusedList
        if (fl != null) {
            val bi = note.blocks.indexOf(fl.second)
            if (bi >= 0) {
                note.blocks.add(bi + 1, b)
                rebuildBlocks()
                return
            }
        }
        // fallback: insert before a trailing empty text block if present
        val last = note.blocks.lastOrNull()
        val idx = if (last is Block.Text && last.text.isBlank()) note.blocks.size - 1 else note.blocks.size
        note.blocks.add(idx, b)
        rebuildBlocks()
    }

    internal fun removeBlock(index: Int) {
        note.blocks.removeAt(index)
        rebuildBlocks()
        updateMeta()
        scheduleSnapshot()
    }

    private fun applyEditingOutcome(o: ListEditing.Outcome) {
        pendingFocusBlock = o.focusBlock
        pendingFocusItem = o.focusItem
        pendingSel = o.sel
    }

    internal fun enterOnCheckItem(b: Block.Checklist, ii: Int, item: CheckItem, caret: Int = -1): Boolean {
        // only swallow a true duplicate dispatch of the same press; two real
        // presses are always more than this apart
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastEnterAt < 40) return true
        lastEnterAt = now
        snapshotNow()
        val o = ListEditing.enterOnItem(note.blocks, Note.TYPE_NOTE, b, ii, caret)
        applyEditingOutcome(o)
        rebuildBlocks()
        if (o.focusTitle) editTitle.requestFocus()
        scheduleSnapshot()
        updateMeta()
        return true
    }

    internal fun backspaceOnCheckItem(b: Block.Checklist, ii: Int, item: CheckItem) {
        val o = ListEditing.backspaceOnItem(note.blocks, Note.TYPE_NOTE, b, ii)
        applyEditingOutcome(o)
        rebuildBlocks()
        scheduleSnapshot()
        updateMeta()
    }

    /** Backspace at the very start of a text block: delete it when empty, or merge
     *  it into the previous text block. Returns true when the event was consumed. */
    /** Uniform Enter for text blocks (BlockOps): every IME path ends here
     *  through the text watcher, so there is exactly one rule - Enter on an
     *  empty line exits the heading/quote style (empty lines removed), any
     *  other Enter stays a plain newline inside the block. */
    internal fun handleEnterOnText(b: Block.Text, p: Int) {
        val o = BlockOps.enterOnText(b, p)
        if (!o.structural) return
        val bi = note.blocks.indexOf(b)
        if (bi < 0) return
        snapshotNow()
        note.blocks.removeAt(bi)
        note.blocks.addAll(bi, o.pieces)
        pendingFocusBlock = bi + o.focusPiece
        pendingFocusItem = -2
        pendingSel = 0
        rebuildBlocks()
        scheduleSnapshot()
        updateMeta()
    }

    /** The text block that actions should target: the currently focused
     *  EditText resolved to its LIVE block object (the view's tag is rebound
     *  on every rebuild; the cached focusedText pair can go stale). */
    internal fun currentTextTarget(): Pair<EditText, Block.Text>? {
        if (::blocksContainer.isInitialized) {
            for (i in 0 until blocksContainer.childCount) {
                val et = blocksContainer.getChildAt(i) as? EditText ?: continue
                if (et.isFocused) {
                    val b = et.getTag(R.id.tag_block) as? Block.Text
                    if (b != null && note.blocks.contains(b)) return et to b
                }
            }
        }
        val ft = focusedText
        if (ft != null && note.blocks.contains(ft.second)) return ft
        return null
    }

    internal fun backspaceAtTextStart(index: Int, b: Block.Text): Boolean {
        // a styled block first turns back into a plain paragraph
        if (BlockOps.clearParagraphStyles(b)) {
            snapshotNow()
            rebuildBlocks()
            scheduleSnapshot()
            updateMeta()
            return true
        }
        if (index <= 0) return false
        val prev = note.blocks.getOrNull(index - 1) ?: return false
        if (b.text.isNotEmpty() && prev !is Block.Text) return false
        snapshotNow()
        val o = ListEditing.backspaceAtTextStart(note.blocks, index)
        applyEditingOutcome(o)
        rebuildBlocks()
        scheduleSnapshot()
        updateMeta()
        return true
    }

    internal fun showImageMenu(anchor: View, b: Block.Image) {
        val names = listOf(getString(R.string.size_large), getString(R.string.size_medium), getString(R.string.size_small))
        val items = names.mapIndexed { i, name -> PopupItem(name, b.size == i) } +
            PopupItem(getString(R.string.delete), red = true)
        smallPopup(anchor, items, centered = true) { i ->
            if (i in 0..2) {
                b.size = i
                snapshotNow()
                rebuildBlocks()
                scheduleSnapshot()
            } else {
                snapshotNow()
                val bi = note.blocks.indexOf(b)
                if (bi >= 0) removeBlock(bi)
            }
        }
    }


    private fun opt(base: String, active: Boolean) = if (active) "\u2713 $base" else base

    private data class PopupItem(val label: String, val active: Boolean = false, val red: Boolean = false)

    /** Small shared popup: white surface, slightly rounded corners, narrow.
     *  Non-focusable so the editor keeps focus and the keyboard stays open.
     *  [centered]: image menu shows in the middle of the screen; the format-bar
     *  menus open UPWARD above their anchor so the keyboard never covers them.
     *  Shown via anchor.post so the opening touch cannot dismiss it (v35). */
    private fun smallPopup(anchor: View, items: List<PopupItem>, centered: Boolean = false, dropDown: Boolean = false, onPick: (Int) -> Unit) {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
        }
        val pw = android.widget.PopupWindow(
            col, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, true)
        items.forEachIndexed { i, item ->
            val tv = TextView(this).apply {
                text = opt(item.label, item.active)
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@EditorActivity,
                    if (item.red) R.color.red_record else R.color.text_main))
                setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
                setOnClickListener {
                    pw.dismiss()
                    onPick(i)
                }
            }
            col.addView(tv)
        }
        pw.setBackgroundDrawable(ContextCompat.getDrawable(this, R.drawable.popup_bg))
        pw.elevation = 8 * d
        // non-focusable: the editor keeps focus and the soft keyboard stays open;
        // a focusable popup hid the keyboard, the relayout then dismissed it.
        // Touches still reach the items; background + outsideTouchable dismiss.
        pw.isFocusable = false
        pw.isTouchable = true
        pw.isOutsideTouchable = true
        pw.inputMethodMode = android.widget.PopupWindow.INPUT_METHOD_NOT_NEEDED
        anchor.post {
            // the screen may be gone by the time the post runs (back, rotation)
            if (isFinishing || isDestroyed || !anchor.isAttachedToWindow) return@post
            if (centered) {
                try { pw.showAtLocation(anchor, android.view.Gravity.CENTER, 0, 0) } catch (_: Exception) {}
                return@post
            }
            // measure, then place fully above the anchor, clamped to the screen
            col.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            val pw2 = col.measuredWidth
            val ph = col.measuredHeight
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            val screenW = resources.displayMetrics.widthPixels
            val margin = (8 * d).toInt()
            val x = (loc[0] + anchor.width / 2 - pw2 / 2).coerceIn(margin, (screenW - pw2 - margin).coerceAtLeast(margin))
            // dropDown: just under the anchor (top-corner overflow); default: above
            val y = if (dropDown) loc[1] + anchor.height + margin
                    else (loc[1] - ph - margin).coerceAtLeast(margin)
            try { pw.showAtLocation(anchor, android.view.Gravity.TOP or android.view.Gravity.LEFT, x, y) } catch (_: Exception) {}
        }
    }

    private fun showHeadingMenu(anchor: View) {
        val target = currentTextTarget()
        if (target == null) {
            Toast.makeText(this, R.string.hint_body, Toast.LENGTH_SHORT).show()
            return
        }
        val (et, block) = target
        val items = listOf(
            // عادي: strip every format from the selected text/paragraph
            PopupItem(getString(R.string.popup_normal), !BlockOps.isStyled(block) && block.spans.isEmpty()),
            PopupItem(getString(R.string.heading_1), block.heading == 1),
            PopupItem(getString(R.string.heading_2), block.heading == 2),
            PopupItem(getString(R.string.heading_3), block.heading == 3))
        smallPopup(anchor, items) { i ->
            // the popup keeps the keyboard open, so the text may have changed
            // since it opened: resolve the live target again
            val live = currentTextTarget() ?: (et to block)
            snapshotNow()
            if (i == 0) {
                clearParagraphFormatting(live.first, live.second)
            } else {
                applyStyleToParagraph(live.first, live.second) { b -> b.heading = if (b.heading == i) 0 else i }
            }
        }
    }

    /** عادي: the selected text (or the current paragraph) goes back to plain:
     *  no heading, quote, bold, italic, strike, or inline styles. */
    internal fun clearParagraphFormatting(et: EditText, block: Block.Text) =
        applyStyleToParagraph(et, block) { b ->
            b.heading = 0; b.quote = false; b.bold = false; b.italic = false; b.strike = false
            b.spans.clear()
        }

    private fun showListMenu(anchor: View) {
        val listTarget = focusedList?.takeIf { note.blocks.contains(it.second) }
        if (listTarget == null && currentTextTarget() == null) {
            Toast.makeText(this, R.string.hint_body, Toast.LENGTH_SHORT).show()
            return
        }
        val kind = listTarget?.second?.kind
        smallPopup(anchor, listOf(
            PopupItem(getString(R.string.list_bullet), kind == Block.Checklist.KIND_BULLET),
            PopupItem(getString(R.string.list_number), kind == Block.Checklist.KIND_NUMBER),
            PopupItem(getString(R.string.list_check), kind == Block.Checklist.KIND_CHECK))) { i ->
            toggleList(when (i) {
                0 -> Block.Checklist.KIND_BULLET
                1 -> Block.Checklist.KIND_NUMBER
                else -> Block.Checklist.KIND_CHECK
            })
        }
    }

    private fun showInlineMenu(anchor: View) {
        val target = currentTextTarget()
        if (target == null) {
            Toast.makeText(this, R.string.hint_body, Toast.LENGTH_SHORT).show()
            return
        }
        val (et, block) = target
        val text = et.text.toString()
        var start = et.selectionStart.coerceIn(0, text.length)
        var end = et.selectionEnd.coerceIn(0, text.length)
        if (start > end) { val t = start; start = end; end = t }
        if (start == end) {
            val w = InlineStyles.wordAround(text, start)
            start = w.first; end = w.second
        }
        val items = listOf(
            PopupItem(getString(R.string.style_bold), InlineStyles.covered(block.spans, InlineStyles.BOLD, start, end)),
            PopupItem(getString(R.string.style_italic), InlineStyles.covered(block.spans, InlineStyles.ITALIC, start, end)),
            PopupItem(getString(R.string.style_underline), InlineStyles.covered(block.spans, InlineStyles.UNDERLINE, start, end)),
            PopupItem(getString(R.string.style_strike), InlineStyles.covered(block.spans, InlineStyles.STRIKE, start, end)))
        smallPopup(anchor, items) { i ->
            if (end <= start) {
                Toast.makeText(this, R.string.select_text_first, Toast.LENGTH_SHORT).show()
                return@smallPopup
            }
            snapshotNow()
            val kind = when (i) {
                0 -> InlineStyles.BOLD
                1 -> InlineStyles.ITALIC
                2 -> InlineStyles.UNDERLINE
                else -> InlineStyles.STRIKE
            }
            InlineStyles.toggle(block.spans, kind, start, end)
            val selS = et.selectionStart.coerceIn(0, et.text.length)
            val selE = et.selectionEnd.coerceIn(0, et.text.length)
            et.setText(renderer.buildStyled(block))
            et.setSelection(minOf(selS, et.text.length), minOf(selE, et.text.length))
            scheduleSnapshot()
        }
    }

    /** Toggle a paragraph-level list type. From a text block: the paragraph under
     *  the cursor becomes a one-item list. From a list of another kind: retype it.
     *  From a list of the same kind: convert the whole list back to plain text. */
    private fun toggleList(kind: Int) {
        val fc = focusedList
        if (fc != null) {
            val (_, cl, ii) = fc
            if (!note.blocks.contains(cl)) {
                // stale reference from before a rebuild: resolve again
                focusedList = null
            } else {
                snapshotNow()
                if (cl.kind == kind) {
                    val bi = note.blocks.indexOf(cl)
                    note.blocks.removeAt(bi)
                    note.blocks.add(bi, Block.Text(cl.items.joinToString("\n") { it.text }))
                    pendingFocusBlock = bi
                    pendingFocusItem = -2
                    pendingSel = 0
                } else {
                    cl.kind = kind
                    pendingFocusBlock = note.blocks.indexOf(cl)
                    pendingFocusItem = ii
                }
                rebuildBlocks()
                scheduleSnapshot()
                return
            }
        }
        val ft = currentTextTarget() ?: return
        val (et, block) = ft
        val bi = note.blocks.indexOf(block)
        if (bi < 0) return
        snapshotNow()
        // every selected line becomes an item; all text is preserved (BlockOps)
        val pieces = BlockOps.convertToList(block, et.text.toString(), et.selectionStart, et.selectionEnd, kind)
        note.blocks.removeAt(bi)
        note.blocks.addAll(bi, pieces)
        pendingFocusBlock = bi + pieces.indexOfFirst { it is Block.Checklist }
        pendingFocusItem = 0
        rebuildBlocks()
        scheduleSnapshot()
    }

    // Apply a style change only to the paragraph under the cursor, or to the
    // selected text: split the text block so the rest keeps its old style.
    /** Toggles quote formatting on the paragraph under the cursor (same
     *  per-paragraph mechanism as headings and bold). */
    private fun toggleQuote() {
        val ft = currentTextTarget()
        if (ft == null) {
            Toast.makeText(this, R.string.hint_body, Toast.LENGTH_SHORT).show()
            return
        }
        val (et, block) = ft
        snapshotNow()
        applyStyleToParagraph(et, block) { it.quote = !it.quote }
    }

    private fun applyStyleToParagraph(et: EditText, block: Block.Text, toggle: (Block.Text) -> Unit) {
        val text = et.text.toString()
        var start = et.selectionStart.coerceIn(0, text.length)
        var end = et.selectionEnd.coerceIn(0, text.length)
        if (start > end) { val t = start; start = end; end = t }
        if (start == end) {
            val nl = if (start == 0) -1 else text.lastIndexOf('\n', start - 1)
            start = if (nl < 0) 0 else nl + 1
            end = text.indexOf('\n', end).let { if (it < 0) text.length else it }
        }
        val bi = note.blocks.indexOf(block)
        if (bi < 0) return
        val mk = { t: String, a: Int, z: Int -> Block.Text(t, block.heading, block.bold, block.italic, block.strike, InlineStyles.slice(block.spans, a, z), block.quote) }
        val (beforeEnd, afterStart) = InlineStyles.splitEdges(text, start, end)
        val before = mk(text.substring(0, beforeEnd), 0, beforeEnd)
        val mid = mk(text.substring(start, end), start, end)
        val after = mk(text.substring(afterStart), afterStart, text.length)
        toggle(mid)
        val pieces = mutableListOf<Block.Text>()
        if (before.text.isNotEmpty()) pieces.add(before)
        pieces.add(mid)
        if (after.text.isNotEmpty()) pieces.add(after)
        note.blocks.removeAt(bi)
        note.blocks.addAll(bi, pieces)
        pendingFocusBlock = bi + pieces.indexOf(mid)
        pendingFocusItem = -2
        pendingSel = mid.text.length
        rebuildBlocks()
        scheduleSnapshot()
    }

    // ---------- overflow ----------

    private fun showOverflow(anchor: View) {
        if (!::note.isInitialized) return
        // same white/dark rounded popup as the format-bar menus, dropping DOWN
        // from the top-corner button
        smallPopup(anchor, listOf(
            PopupItem(getString(R.string.copy_entry)),
            PopupItem(getString(R.string.export_entry)),
            PopupItem(getString(R.string.delete), red = true)), dropDown = true) { i ->
            when (i) {
                0 -> copyNote()
                1 -> { saveSync(); exportTree.launch(null) }
                2 -> confirmDelete()
            }
        }
    }

    private fun confirmDelete() {
        val d = AlertDialog.Builder(this)
            .setMessage(R.string.trash_move_confirm)
            .setPositiveButton(R.string.trash_move) { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val db = Db.get(this@EditorActivity)
                    if (note.id != 0L) db.trashNote(note.id)
                    withContext(Dispatchers.Main) { finish() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(d)
    }

    // ---------- audio ----------

    private fun toggleRecording() {
        if (audio.isRecording) { stopRecording(); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startRecording()
    }

    private fun startRecording() {
        if (audio.startRecording()) {
            recordingBar.visibility = View.VISIBLE
        } else {
            recordingBar.visibility = View.GONE
            Toast.makeText(this, R.string.record_error_start, Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopRecording() {
        if (!audio.isRecording) return
        recordingBar.visibility = View.GONE
        val res = audio.stopRecording()
        if (res == null) {
            Toast.makeText(this, R.string.record_error_save, Toast.LENGTH_SHORT).show()
            return
        }
        snapshotNow()
        addAudioUnderAlbum(Block.Audio(res.first, res.second))
        updateMeta()
        scheduleSnapshot()
    }

    internal fun togglePlay(b: Block.Audio, btn: ImageButton) {
        if (audio.isPlaying) { audio.stopPlayer(); btn.setImageResource(R.drawable.ic_play); return }
        if (audio.play(b.path) { btn.setImageResource(R.drawable.ic_play) }) {
            btn.setImageResource(R.drawable.ic_pause)
        }
    }

    internal fun stopPlayer() {
        audio.stopPlayer()
    }

    // ---------- image ----------

    internal fun openImage(path: String) {
        try {
            val n = note
            val album = n.blocks.filterIsInstance<Block.Album>().firstOrNull { path in it.paths }
            val list = album?.paths?.toTypedArray() ?: arrayOf(path)
            startActivity(Intent(this, PhotoPagerActivity::class.java)
                .putExtra("paths", list).putExtra("index", list.indexOf(path).coerceAtLeast(0)))
        } catch (_: Exception) {}
    }


    // ---------- journal: date, mood, location, attachments sheet ----------

    private fun editEntryDate() {
        if (!::note.isInitialized) return
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = note.entryDate }
        if (isFinishing || isDestroyed) return
        fun apply(c: java.util.Calendar) {
            note.entryDate = c.timeInMillis
            updateMeta()
            saveSync()
        }
        fun askTime() {
            try {
                TimePickerDialog(PickerCtx.wrap(this), { _, hh, mm ->
                    cal.set(java.util.Calendar.HOUR_OF_DAY, hh)
                    cal.set(java.util.Calendar.MINUTE, mm)
                    apply(cal)
                }, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE), Fmt.is24).show()
            } catch (_: Exception) {}
        }
        // the date is applied as soon as it is confirmed; the time step only refines it
        val onDate = DatePickerDialog.OnDateSetListener { _, y, m, d ->
            cal.set(y, m, d, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE), 0)
            apply(cal)
            askTime()
        }
        val y0 = cal.get(java.util.Calendar.YEAR); val m0 = cal.get(java.util.Calendar.MONTH)
        val d0 = cal.get(java.util.Calendar.DAY_OF_MONTH)
        try { DatePickerDialog(PickerCtx.wrap(this), onDate, y0, m0, d0).show() }
        catch (_: Exception) {
            try { DatePickerDialog(this, onDate, y0, m0, d0).show() } catch (_: Exception) {}
        }
    }

    /** Full emoji grid (report's "more" option), opened from the mood row or
     *  the emoji beside the title. A pick becomes the custom mood emoji. */
    private fun showEmojiPicker() {
        if (!::note.isInitialized) return
        val d = resources.displayMetrics.density
        val rv = androidx.recyclerview.widget.RecyclerView(this).apply {
            layoutManager = androidx.recyclerview.widget.GridLayoutManager(this@EditorActivity, 7)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (380 * d).toInt())
            setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
            clipToPadding = false
        }
        rv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (340 * d).toInt())
        val search = EditText(this).apply {
            hint = getString(R.string.emoji_search_hint)
            setHintTextColor(ContextCompat.getColor(this@EditorActivity, R.color.text_faint))
            setTextColor(ContextCompat.getColor(this@EditorActivity, R.color.text_main))
            setSingleLine()
            setPadding((20 * d).toInt(), (10 * d).toInt(), (20 * d).toInt(), (10 * d).toInt())
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(rv)
        }
        val dlg = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.emoji_picker_title)
            .setView(wrap)
            .setNeutralButton(R.string.mood_clear) { _, _ ->
                snapshotNow()
                note.mood = -1
                note.moodCustom = ""
                refreshMoodLoc()
                saveSync()
            }
            .show()
        var base: List<String> = Moods.all()
        var list: List<String> = base
        lifecycleScope.launch {
            val ordered = withContext(Dispatchers.IO) { Moods.warm(this@EditorActivity); Moods.orderedByUse(Db.get(this@EditorActivity).listNotes()) }
            base = ordered
            list = if (search.text.isNullOrBlank()) base else Moods.search(this@EditorActivity, base, search.text.toString())
            rv.adapter?.notifyDataSetChanged()
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                list = Moods.search(this@EditorActivity, base, s?.toString() ?: "")
                rv.adapter?.notifyDataSetChanged()
                rv.scrollToPosition(0)
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })
        rv.adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
            override fun getItemCount() = list.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
                object : androidx.recyclerview.widget.RecyclerView.ViewHolder(TextView(parent.context).apply {
                    textSize = 24f
                    gravity = Gravity.CENTER
                    val pad = (7 * d).toInt()
                    setPadding(0, pad, 0, pad)
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                }) {}
            override fun onBindViewHolder(h: androidx.recyclerview.widget.RecyclerView.ViewHolder, pos: Int) {
                val tv = h.itemView as TextView
                val em = list[pos]
                tv.text = em
                tv.setOnClickListener {
                    snapshotNow()
                    note.mood = -1
                    note.moodCustom = em
                    refreshMoodLoc()
                    saveSync()
                    dlg.dismiss()
                }
            }
        }
        Accent.tintDialog(dlg)
    }

    /** Multi-pick photos into the album block under the title. */
    private val pickAlbumImages = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        lifecycleScope.launch {
            val names = mutableListOf<String>()
            for (u in uris) {
                val name = withContext(Dispatchers.IO) { MediaFiles.import(this@EditorActivity, u) }
                if (name != null) names.add(name)
            }
            if (names.isEmpty() || !::note.isInitialized) return@launch
            val album = note.blocks.filterIsInstance<Block.Album>().firstOrNull() ?: return@launch
            snapshotNow()
            album.paths.addAll(names)
            rebuildBlocks()
            updateMeta()
            scheduleSnapshot()
        }
    }

    internal fun addAlbumPhotos() {
        pickAlbumImages.launch("image/*")
    }

    internal fun confirmDeleteAlbumPhoto(album: Block.Album, path: String) {
        val d = androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(R.string.delete_photo_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                snapshotNow()
                album.paths.remove(path)
                rebuildBlocks()
                scheduleSnapshot()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(d)
    }

    private fun wireMoodLoc() {
        findViewById<TextView>(R.id.titleMood).setOnClickListener { showEmojiPicker() }
        findViewById<TextView>(R.id.locChip).setOnClickListener { anchor ->
            if (!::note.isInitialized) return@setOnClickListener
            smallPopup(anchor, listOf(
                PopupItem(getString(R.string.loc_open_maps)),
                PopupItem(getString(R.string.location_change)),
                PopupItem(getString(R.string.location_remove), red = true))) { i ->
                if (i == 0) MapsOpen.open(this, note)
                else if (i == 1) requestLocation() else {
                    snapshotNow()
                    note.hasLoc = false; note.locLabel = ""; note.lat = 0.0; note.lon = 0.0
                    refreshMoodLoc()
                    saveSync()
                }
            }
        }
    }

    internal fun refreshMoodLoc() {
        if (!::note.isInitialized) return
        val tm = findViewById<TextView>(R.id.titleMood)
        val disp = Moods.display(note)
        tm.text = disp.ifEmpty { Moods.PLACEHOLDER }
        tm.alpha = if (disp.isEmpty()) 0.30f else 1.0f
        val chip = findViewById<TextView>(R.id.locChip)
        val show = note.hasLoc
        chip.visibility = if (show) View.VISIBLE else View.GONE
        if (show) chip.text = "📍 " + note.locLabel.ifBlank { getString(R.string.location_default) }
    }

    private val locPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) captureLocation()
        else Toast.makeText(this, R.string.location_permission, Toast.LENGTH_LONG).show()
    }

    private fun requestLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) {
            captureLocation()
        } else {
            locPermission.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    private fun captureLocation() {
        if (waitingLocation) return
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        var best: android.location.Location? = null
        try {
            for (p in lm.getProviders(true)) {
                val l = try { lm.getLastKnownLocation(p) } catch (_: SecurityException) { null }
                if (l != null && (best == null || l.time > best.time)) best = l
            }
        } catch (_: Exception) {}
        best?.let { askLocationLabel(it); return }
        // no cached fix: ask for one fresh update, with a timeout guard
        val provider = when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
        if (provider == null) {
            Toast.makeText(this, R.string.location_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        waitingLocation = true
        val listener = object : android.location.LocationListener {
            override fun onLocationChanged(l: android.location.Location) {
                waitingLocation = false
                locListener = null
                try { lm.removeUpdates(this) } catch (_: Exception) {}
                if (!isFinishing && !isDestroyed) askLocationLabel(l)
            }
        }
        locListener = listener
        try {
            lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (_: Exception) {
            waitingLocation = false
            locListener = null
            return
        }
        handler.postDelayed({
            if (waitingLocation) {
                waitingLocation = false
                locListener = null
                try { lm.removeUpdates(listener) } catch (_: Exception) {}
                Toast.makeText(this, R.string.location_unavailable, Toast.LENGTH_SHORT).show()
            }
        }, 9000)
    }

    private fun askLocationLabel(l: android.location.Location) {
        val input = EditText(this).apply {
            hint = getString(R.string.location_name_hint)
            setHintTextColor(ContextCompat.getColor(this@EditorActivity, R.color.text_faint))
            setTextColor(ContextCompat.getColor(this@EditorActivity, R.color.text_main))
            val d = resources.displayMetrics.density
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
        }
        val d = AlertDialog.Builder(this)
            .setTitle(R.string.location_label)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                snapshotNow()
                note.hasLoc = true
                note.lat = l.latitude
                note.lon = l.longitude
                note.locLabel = input.text.toString().trim()
                refreshMoodLoc()
                saveSync()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(d)
    }

    /** Choose how to add a location: GPS, coordinates/link, or a name. No internet needed. */
    private fun showLocationDialog() {
        if (!::note.isInitialized) return
        val ch = AlertDialog.Builder(this)
            .setTitle(R.string.location_label)
            .setItems(arrayOf(getString(R.string.location_add), getString(R.string.loc_opt_coords), getString(R.string.loc_opt_name))) { _, i ->
                if (i == 0) requestLocation() else showLocationInput(i == 2)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(ch)
    }

    private fun showLocationInput(nameOnly: Boolean) {
        val d0 = resources.displayMetrics.density
        val input = EditText(this).apply {
            hint = getString(if (nameOnly) R.string.location_name_hint else R.string.loc_input_hint)
            setHintTextColor(ContextCompat.getColor(this@EditorActivity, R.color.text_faint))
            setTextColor(ContextCompat.getColor(this@EditorActivity, R.color.text_main))
            minLines = 2; maxLines = 5
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            setPadding((20 * d0).toInt(), (8 * d0).toInt(), (20 * d0).toInt(), (8 * d0).toInt())
        }
        val b = AlertDialog.Builder(this)
            .setTitle(R.string.location_label)
            .setView(input)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
        if (!nameOnly) b.setMessage(R.string.loc_input_help)
        val dlg = b.show()
        Accent.tintDialog(dlg)
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val r = if (nameOnly) LocParse.Result(input.text.toString().trim(), null, null)
                else LocParse.parse(input.text.toString())
            if (r.unresolvedLink) {
                Toast.makeText(this, R.string.loc_link_unresolved, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (r.label.isBlank() && r.lat == null) { dlg.dismiss(); return@setOnClickListener }
            snapshotNow()
            note.hasLoc = true
            note.locLabel = r.label
            note.lat = r.lat ?: 0.0
            note.lon = r.lon ?: 0.0
            refreshMoodLoc()
            saveSync()
            dlg.dismiss()
        }
    }

    private fun showAttachSheet() {
        if (!::note.isInitialized) return
        val dlg = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val v = layoutInflater.inflate(R.layout.sheet_attach, null)
        dlg.setContentView(v)
        v.findViewById<View>(R.id.tilePhoto).setOnClickListener {
            dlg.dismiss(); addAlbumPhotos()
        }
        v.findViewById<View>(R.id.tileAudio).setOnClickListener {
            dlg.dismiss(); toggleRecording()
        }
        v.findViewById<View>(R.id.tileLocation).setOnClickListener {
            dlg.dismiss(); showLocationDialog()
        }
        listOf(R.id.moodS0, R.id.moodS1, R.id.moodS2, R.id.moodS3).forEachIndexed { i, id ->
            v.findViewById<TextView>(id).setOnClickListener {
                snapshotNow()
                note.mood = if (note.mood == i) -1 else i
                note.moodCustom = ""
                refreshMoodLoc()
                saveSync()
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    // ---------- undo / redo ----------

    private fun currentSnap(): Pair<String, String> = note.title to note.blocksJson()

    internal fun snapshotNow() {
        if (restoring || !::note.isInitialized) return
        undoMgr.push(currentSnap())
    }

    internal fun scheduleSnapshot() {
        if (restoring) return
        snapshotRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { snapshotNow() }
        snapshotRunnable = r
        handler.postDelayed(r, 800)
        // trusted autosave: every edit also schedules a real save, and the
        // status line shows «saving / saved / failed» around it
        saveRunnable?.let { handler.removeCallbacks(it) }
        val sr = Runnable { saveSync() }
        saveRunnable = sr
        handler.postDelayed(sr, 1500)
    }

    private fun undo() {
        snapshotRunnable?.let { handler.removeCallbacks(it) }
        val s = undoMgr.undo(currentSnap()) ?: return
        restore(s)
    }

    private fun redo() {
        snapshotRunnable?.let { handler.removeCallbacks(it) }
        val s = undoMgr.redo(currentSnap()) ?: return
        restore(s)
    }

    private fun restore(s: Pair<String, String>) {
        restoring = true
        note.title = s.first
        note.blocks = Note.parseBlocks(s.second)
        editTitle.setText(note.title)
        rebuildBlocks()
        restoring = false
        updateMeta()
    }

    // ---------- meta & save ----------

    internal fun updateMeta() {
        if (!::note.isInitialized) return
        metaChars.text = "${note.charCount()} ${getString(R.string.chars_unit)}"
        metaDate.text = Fmt.entryFull(note.entryDate)
    }

    /** The whole note as plain text: title, paragraphs, checklist items. */
    internal fun notePlainText(): String {
        val sb = StringBuilder()
        if (note.title.isNotBlank()) sb.append(note.title).append("\n\n")
        note.blocks.forEach { b ->
            when (b) {
                is Block.Text -> if (b.text.isNotBlank()) sb.append(b.text.trim()).append("\n\n")
                is Block.Checklist -> b.items.filter { it.text.isNotBlank() }
                    .forEach { sb.append(it.text).append('\n') }
                is Block.Image -> sb.append(getString(if (b.drawing) R.string.ph_drawing else R.string.ph_image)).append("\n\n")
                is Block.Audio -> sb.append(getString(R.string.ph_audio)).append("\n\n")
                is Block.Album -> {}
            }
        }
        return sb.toString().trim()
    }

    /** "نسخ الملاحظة": the whole note to the clipboard, with a flash toast. */
    private fun copyNote() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("note", notePlainText()))
        Toast.makeText(this, R.string.entry_copied, Toast.LENGTH_SHORT).show()
    }

    internal fun saveSync() {
        if (!::note.isInitialized) return
        saveStatus.text = getString(R.string.saving)
        NoteSaver.save(this, note) { ok ->
            if (!isFinishing && !isDestroyed) {
                saveStatus.text = getString(if (ok) R.string.saved else R.string.save_failed)
            }
        }
        // a new entry now has its id: if the screen is recreated (rotation, theme) it
        // must reopen THIS entry, not start a second blank one
        if (note.id > 0L) {
            intent.putExtra("note_id", note.id)
            intent.putExtra("is_new", false)
        }
    }

    private fun saveAndFinish() {
        saveSync()
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::note.isInitialized && note.id > 0L) outState.putLong("note_id", note.id)
    }

    override fun onPause() {
        super.onPause()
        saveRunnable?.let { handler.removeCallbacks(it) }
        focusedText?.let { (te, tb) -> renderer.commitMentions(te, tb) }
        // finish and attach any in-progress recording instead of losing the mic
        if (audio.isRecording) stopRecording()
        stopPlayer()
        saveSync()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopPlayer()
        audio.releaseRecorder()
        // a pending location request would keep this screen alive and pop a dialog on a dead window
        locListener?.let { l ->
            try { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(l) } catch (_: Exception) {}
        }
        locListener = null
        waitingLocation = false
        handler.removeCallbacksAndMessages(null)
    }
}
