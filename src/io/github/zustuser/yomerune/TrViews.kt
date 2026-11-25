package io.github.zustuser.yomerune

import android.content.Context
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast

/** Widgets that translate the Korean texts set on them (see [Tr]); the code keeps writing Korean. */
object TrViews {
    /** A toast with the text translated to the chosen language. */
    @JvmStatic
    fun toast(c: Context, text: CharSequence?, duration: Int): Toast = Toast.makeText(c, Tr.t(text), duration)
}

open class TrTextView(c: Context) : TextView(c) {
    override fun setText(text: CharSequence?, type: BufferType?) = super.setText(Tr.t(text), type)

    override fun setContentDescription(contentDescription: CharSequence?) = super.setContentDescription(Tr.t(contentDescription))
}

open class TrButton(c: Context) : Button(c) {
    override fun setText(text: CharSequence?, type: BufferType?) = super.setText(Tr.t(text), type)

    override fun setContentDescription(contentDescription: CharSequence?) = super.setContentDescription(Tr.t(contentDescription))
}

open class TrCheckBox(c: Context) : CheckBox(c) {
    override fun setText(text: CharSequence?, type: BufferType?) = super.setText(Tr.t(text), type)
}

open class TrRadioButton(c: Context) : RadioButton(c) {
    override fun setText(text: CharSequence?, type: BufferType?) = super.setText(Tr.t(text), type)
}

open class TrEditText(c: Context) : EditText(c)
