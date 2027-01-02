package com.nuvio.app.core.ui

import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.COM.COMUtils
import com.sun.jna.platform.win32.Guid.CLSID
import com.sun.jna.platform.win32.Guid.IID
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.WTypes
import com.sun.jna.platform.win32.WinNT.HRESULT
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.Window
import java.io.File
import java.lang.ref.Reference
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.concurrent.thread

/** The computer's own file and folder dialogs. Call these on the AWT event thread. */
internal object DesktopFileDialogs {
    /** Chooses files with one of [extensions]. Empty when the user cancels. */
    fun openFiles(title: String, filterName: String, extensions: List<String>, multiple: Boolean = false): List<File> {
        val owner = activeWindow()
        val picked = if (DesktopHostOs.current == DesktopHostOs.WINDOWS) {
            // AWT opens the dialog of Windows XP, which cannot filter by type either.
            WindowsDialog.files(owner, title, filterName, extensions, multiple)
        } else if (DesktopHostOs.current == DesktopHostOs.LINUX) {
            // AWT's own Linux dialog is worse than Swing's, and its GTK one is off (see build.gradle.kts).
            val picker = JFileChooser().apply {
                dialogTitle = title
                isMultiSelectionEnabled = multiple
                isAcceptAllFileFilterUsed = false
                fileFilter = FileNameExtensionFilter(filterName, *extensions.toTypedArray())
            }
            if (picker.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) emptyList()
            else if (multiple) picker.selectedFiles.toList() else listOfNotNull(picker.selectedFile)
        } else {
            val dialog = FileDialog(owner as? Frame, title, FileDialog.LOAD)
            try {
                dialog.isMultipleMode = multiple
                dialog.setFilenameFilter { _, name -> hasExtension(name, extensions) }
                dialog.isVisible = true
                dialog.files.toList()
            } finally {
                dialog.dispose()
            }
        }
        // Every one of these dialogs lets the user type another name.
        return picked.filter { hasExtension(it.name, extensions) }
    }

    /** Chooses a folder, starting in [current]. Null when the user cancels. */
    fun openFolder(current: File?): File? {
        val owner = activeWindow()
        if (DesktopHostOs.current == DesktopHostOs.WINDOWS) return WindowsDialog.folder(owner, current)
        val picker = JFileChooser(current).apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        return when (picker.showOpenDialog(owner)) {
            JFileChooser.APPROVE_OPTION -> picker.selectedFile
            JFileChooser.CANCEL_OPTION -> null
            else -> error("The folder picker is unavailable")
        }
    }

    internal fun windowsPatterns(extensions: List<String>) = extensions.joinToString(";") { "*.$it" }

    internal fun hasExtension(name: String, extensions: List<String>) =
        extensions.any { name.endsWith(".$it", ignoreCase = true) }

    private fun activeWindow(): Window? = Frame.getFrames().firstOrNull { it.isActive }
}

/** `IFileOpenDialog`, the file and folder picker of Explorer. Java has neither. */
private object WindowsDialog {
    private val CLSID_FILE_OPEN_DIALOG = CLSID("DC1C5A9C-E88A-4DDE-A5A1-60F82A20AEF7")
    private val IID_FILE_OPEN_DIALOG = IID("D57C7288-D4AD-4768-BE02-9D969532D960")
    private val IID_SHELL_ITEM = IID("43826D1E-E718-42EE-BC55-A1E261C37BFE")
    private const val FOS_PICKFOLDERS = 0x20
    private const val FOS_FORCEFILESYSTEM = 0x40
    private const val FOS_ALLOWMULTISELECT = 0x200
    private const val FOS_FILEMUSTEXIST = 0x1000
    private const val SIGDN_FILESYSPATH = 0x80058000.toInt()
    private const val CANCELLED = 0x800704C7.toInt()

    // Places in the COM method tables, counted from IUnknown's QueryInterface at 0.
    private const val RELEASE = 2
    private const val DIALOG_SHOW = 3
    private const val DIALOG_SET_FILE_TYPES = 4
    private const val DIALOG_SET_OPTIONS = 9
    private const val DIALOG_GET_OPTIONS = 10
    private const val DIALOG_SET_FOLDER = 12
    private const val DIALOG_SET_TITLE = 17
    private const val DIALOG_GET_RESULTS = 27
    private const val LIST_GET_COUNT = 7
    private const val LIST_GET_ITEM = 8
    private const val ITEM_GET_DISPLAY_NAME = 5

    fun folder(owner: Window?, current: File?): File? = show(owner, FOS_PICKFOLDERS) { dialog ->
        current?.let { start(dialog, it) }
    }.firstOrNull()

    fun files(owner: Window?, title: String, filterName: String, extensions: List<String>, multiple: Boolean): List<File> {
        // COMDLG_FILTERSPEC: the name, then the patterns. They must outlive the dialog.
        val name = WString(filterName)
        val patterns = WString(DesktopFileDialogs.windowsPatterns(extensions))
        val text = listOf(name, patterns).map { value ->
            Memory((value.length + 1L) * Native.WCHAR_SIZE).apply { setWideString(0, value.toString()) }
        }
        val filter = Memory(2L * Native.POINTER_SIZE).apply {
            text.forEachIndexed { index, value -> setPointer(index * Native.POINTER_SIZE.toLong(), value) }
        }
        return show(owner, FOS_FILEMUSTEXIST or (if (multiple) FOS_ALLOWMULTISELECT else 0)) { dialog ->
            check(call(dialog, DIALOG_SET_TITLE, WString(title)))
            check(call(dialog, DIALOG_SET_FILE_TYPES, 1, filter))
        }.also { Reference.reachabilityFence(text) }
    }

    /** The dialog has a thread of its own, and the app goes on drawing while it is open. */
    private fun show(owner: Window?, options: Int, prepare: (Pointer) -> Unit): List<File> {
        val handle = owner?.let(Native::getWindowPointer)
        val loop = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
        var result: Result<List<File>> = Result.success(emptyList())
        // Started from inside the loop, as one that ends before it began would never return.
        SwingUtilities.invokeLater {
            thread(name = "File dialog", isDaemon = true) {
                result = runCatching { choose(handle, options, prepare) }
                SwingUtilities.invokeLater { loop.exit() }
            }
        }
        check(loop.enter()) { "The file picker is unavailable" }
        return result.getOrThrow()
    }

    private fun choose(owner: Pointer?, wanted: Int, prepare: (Pointer) -> Unit): List<File> {
        val opened = Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED)
        try {
            val reference = PointerByReference()
            COMUtils.checkRC(Ole32.INSTANCE.CoCreateInstance(CLSID_FILE_OPEN_DIALOG, null, WTypes.CLSCTX_INPROC_SERVER,
                IID_FILE_OPEN_DIALOG, reference))
            val dialog = reference.value
            try {
                val options = IntByReference()
                check(call(dialog, DIALOG_GET_OPTIONS, options))
                check(call(dialog, DIALOG_SET_OPTIONS, options.value or wanted or FOS_FORCEFILESYSTEM))
                prepare(dialog)
                val result = call(dialog, DIALOG_SHOW, owner)
                if (result == CANCELLED) return emptyList()
                check(result)
                val list = PointerByReference()
                check(call(dialog, DIALOG_GET_RESULTS, list))
                return try { paths(list.value) } finally { call(list.value, RELEASE) }
            } finally {
                call(dialog, RELEASE)
            }
        } finally {
            if (COMUtils.SUCCEEDED(opened)) Ole32.INSTANCE.CoUninitialize()
        }
    }

    /** A folder that is gone only means the dialog opens where it last was. */
    private fun start(dialog: Pointer, folder: File) {
        val item = PointerByReference()
        val create = Function.getFunction("shell32", "SHCreateItemFromParsingName", Function.ALT_CONVENTION)
        if (create.invokeInt(arrayOf(WString(folder.absolutePath), null, IID_SHELL_ITEM, item)) < 0) return
        try { call(dialog, DIALOG_SET_FOLDER, item.value) } finally { call(item.value, RELEASE) }
    }

    private fun paths(list: Pointer): List<File> {
        val count = IntByReference()
        check(call(list, LIST_GET_COUNT, count))
        return List(count.value) { index ->
            val item = PointerByReference()
            check(call(list, LIST_GET_ITEM, index, item))
            try { path(item.value) } finally { call(item.value, RELEASE) }
        }
    }

    private fun path(item: Pointer): File {
        val name = PointerByReference()
        check(call(item, ITEM_GET_DISPLAY_NAME, SIGDN_FILESYSPATH, name))
        return try { File(name.value.getWideString(0)) } finally { Ole32.INSTANCE.CoTaskMemFree(name.value) }
    }

    private fun check(result: Int) = COMUtils.checkRC(HRESULT(result))

    private fun call(target: Pointer, method: Int, vararg arguments: Any?): Int =
        Function.getFunction(target.getPointer(0).getPointer(method * Native.POINTER_SIZE.toLong()), Function.ALT_CONVENTION)
            .invokeInt(arrayOf(target, *arguments))
}
