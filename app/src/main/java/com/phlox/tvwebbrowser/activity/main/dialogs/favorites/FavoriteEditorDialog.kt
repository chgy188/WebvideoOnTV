package com.phlox.tvwebbrowser.activity.main.dialogs.favorites

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.model.FavoriteItem

/**
 * 首页卡片的表单（名称 + 地址）。新增时同一个弹窗里直接带二维码和两个输入框：
 * 手机扫码后把「名字 + 网址」发过来，电视端校验通过就自动保存并关窗，不需要再确认。
 */
class FavoriteEditorDialog(
    private val context: Context,
    private val callback: Callback,
    private val item: FavoriteItem
) {
    interface Callback {
        fun onDone(item: FavoriteItem)
    }

    fun show() {
        val form = LayoutInflater.from(context).inflate(R.layout.dialog_new_favorite_item, null)
        val etTitle = form.findViewById<EditText>(R.id.etTitle)
        val etUrl = form.findViewById<EditText>(R.id.etUrl)
        etTitle.setText(item.title)
        etUrl.setText(item.url)
        etTitle.isFocusableInTouchMode = true
        etUrl.isFocusableInTouchMode = true

        val adding = item.id == 0L
        val qrPanel = if (adding && context is AppCompatActivity) AddCardQrPanel(context) else null
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(form)
        }

        fun commit() {
            item.title = etTitle.text.toString()
            var urlStr = etUrl.text.toString().trim()
            if (urlStr.isEmpty()) return
            //add https:// if url not starts with any schema
            if (!urlStr.matches(Regex("^[A-Za-z]+://.*$"))) {
                urlStr = "https://$urlStr"
            }
            item.url = urlStr
            callback.onDone(item)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(if (adding) R.string.new_bookmark else R.string.edit)
            .setView(content)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.done) { _, _ -> commit() }
            .create()
        dialog.setOnDismissListener { qrPanel?.stop() }
        dialog.show()

        val btnDone = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val btnCancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        //触摸模式下弹出按钮默认不可获焦：电视遥控器要能落到「取消 / 完成」
        listOfNotNull(btnDone, btnCancel).forEach {
            it.isFocusable = true
            it.isFocusableInTouchMode = true
        }
        //输入框自己会吞方向键（移光标），手动把 DOWN 交给下一个控件
        fun downGoesTo(from: View, to: View?) {
            to ?: return
            from.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == KeyEvent.KEYCODE_DPAD_CENTER)) {
                    to.requestFocus()
                    true
                } else false
            }
        }
        downGoesTo(etTitle, etUrl)
        downGoesTo(etUrl, btnDone)
        //从按钮往上回到网址框，方便改完再确认
        btnDone.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                etUrl.requestFocus(); true
            } else false
        }
        btnCancel.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                etUrl.requestFocus(); true
            } else false
        }
        if (qrPanel != null) {
            //二维码直接长在弹窗顶部：扫码后自动填两个框，校验通过立即保存并关闭
            val qrView = qrPanel.createView { title, url ->
                if (title.isNotEmpty()) etTitle.setText(title)
                etUrl.setText(url)
                if (etUrl.text.isNotBlank()) {
                    commit()
                    dialog.dismiss()
                }
            }
            content.addView(qrView, 0)
        }
        //新增时二维码排在最上面，等它挂上去、布局跑完再把焦点明确给名称输入框
        etTitle.postDelayed({ if (dialog.isShowing) etTitle.requestFocus() }, 200)
        btnDone.isEnabled = etUrl.text.isNotBlank()
        etUrl.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                btnDone.isEnabled = !s.isNullOrBlank()
            }
        })
        etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE && btnDone.isEnabled) {
                btnDone.performClick()
                true
            } else false
        }
    }
}
