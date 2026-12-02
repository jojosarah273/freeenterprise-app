package com.freeenterprise.app.ff4ui

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * "What's new", read in the app: a blue FF4 window with the notes scrolling inside it.
 *
 * Notes can be long, and the menu's status box holds two lines, so this is a window rather
 * than rows or a browser. The window chrome comes from [FF4Window], the same class every
 * other screen uses, so it reads as part of the game rather than as a dialog bolted on.
 */
class FF4NotesDialog(
    context: Context,
    private val title: String,
    private val body: String,
) : Dialog(context) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawable(ColorDrawable(FF4Theme.BLACK))

        val pad = FF4Theme.contentPadding(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(FF4Theme.BLACK)
            setPadding(pad, pad, pad, pad)
        }

        val heading = TextView(context).apply {
            text = title
            FF4Theme.applyText(context, this)
            setTextColor(FF4Theme.YELLOW)
            setPadding(0, 0, 0, pad)
        }
        root.addView(heading)

        // The notes scroll inside the blue window; the window is the frame.
        val notesWindow = FF4Window(context)
        val text = TextView(context).apply {
            this.text = body
            FF4Theme.applyText(context, this, FF4Theme.textSmallPx(context))
            setTextColor(FF4Theme.WHITE)
            setLineSpacing(0f, 1.15f)
        }
        val scroller = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(text, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }
        notesWindow.addView(scroller, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        root.addView(notesWindow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))

        val hint = TextView(context)
        hint.text = "B  close      scroll  swipe or D-pad"
        FF4Theme.applyText(context, hint, FF4Theme.textSmallPx(context))
        hint.setTextColor(FF4Theme.GREY)
        hint.setPadding(0, pad, 0, 0)
        root.addView(hint)

        setContentView(root)
        window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            dismiss()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
