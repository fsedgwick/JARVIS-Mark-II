package com.google.ai.edge.gallery.ui.tablet

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.text.InputType
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import com.google.ai.edge.gallery.ui.llmchat.memoryUnlocked

private const val SETUP="Enable JARVIS Tablet Controls in Android Accessibility settings first."

// Ignore window events. No screenshots or stored screen data. Only inspect a window on command.
class TabletAccess : AccessibilityService() {
    companion object {
        internal var active:TabletAccess?=null
            private set
    }
    override fun onServiceConnected() { active=this }
    override fun onDestroy() {
        if(active===this) active=null
        super.onDestroy()
    }
    override fun onUnbind(intent:Intent):Boolean {
        if(active===this) active=null
        return super.onUnbind(intent)
    }
    override fun onInterrupt() {}
    override fun onAccessibilityEvent(event:AccessibilityEvent?) {}

    internal fun perform(command:TabletCommand):String {
        if(!memoryUnlocked()) return "Unlock the tablet first."
        val global=when(command.op) {
            Operation.HOME -> GLOBAL_ACTION_HOME
            Operation.BACK -> GLOBAL_ACTION_BACK
            Operation.RECENTS -> GLOBAL_ACTION_RECENTS
            else -> null
        }
        if(global!=null) return if(performGlobalAction(global)) "Done." else "Navigation unavailable."
        val root=rootInActiveWindow ?: return "No active app is available."
        val app=root.packageName?.toString() ?: return "I can't identify the app."
        if(app==packageName || app=="android" || app.startsWith("com.android.systemui") ||
            app.contains("permissioncontroller") || app.contains("packageinstaller") ||
            app.contains("settings") || app.contains("keyguard"))
            return "Use touch on this screen."
        if(command.op==Operation.TYPE) {
            val field=root.findFocus(Node.FOCUS_INPUT) ?: return "Tap a text field first."
            val type=field.inputType
            val variation=type and InputType.TYPE_MASK_VARIATION
            if(!field.isEditable || !field.isEnabled || !field.isVisibleToUser || field.isPassword ||
                field.packageName?.toString()!=app || type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT ||
                variation !in setOf(InputType.TYPE_TEXT_VARIATION_NORMAL,InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE,
                    InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT))
                return "Use a regular text field. I won't type into a protected field."
            val old=if(field.isShowingHintText) "" else field.text?.toString().orEmpty()
            val updated=insertDictation(old,field.textSelectionStart,field.textSelectionEnd,command.argument)
                ?: return "Place the cursor without selecting text and dictate a short phrase."
            val args=Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,updated) }
            return if(field.performAction(Node.ACTION_SET_TEXT,args)) "Typed." else "This field does not support dictation."
        }
        val tapping=command.op==Operation.TAP
        if(tapping && !supportedTap(command.argument)) return "Use touch for that button."
        val action=when(command.op) {
            Operation.DOWN -> Node.ACTION_SCROLL_FORWARD
            Operation.UP -> Node.ACTION_SCROLL_BACKWARD
            Operation.TAP -> Node.ACTION_CLICK
            else -> return "Unsupported action."
        }
        val queue=ArrayDeque<Node>()
        queue.add(root)
        var candidate:Node?=null
        var remaining=250
        while(queue.isNotEmpty()) {
            val node=queue.removeFirst()
            if(!node.isVisibleToUser || !node.isEnabled || node.isPassword || node.packageName?.toString()!=app) continue
            if(tapping) {
                if(node.isClickable && !node.isCheckable && !node.isEditable &&
                    (node.text?.toString()?.trim()?.equals(command.argument,true)==true ||
                     node.contentDescription?.toString()?.trim()?.equals(command.argument,true)==true)) {
                    if(candidate!=null) return "More than one button matches. Please tap it yourself."
                    candidate=node
                }
            } else if(node.isScrollable && node.actionList.any { it.id==action }) {
                candidate=node
                break
            }
            if(node.childCount>remaining) return "This screen is too complex. Use touch here."
            remaining-=node.childCount
            for(i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        if(candidate==null) return if(tapping) "I couldn't find that button." else "No scrollable area found."
        return if(candidate.performAction(action)) "Done." else "That action is unavailable here."
    }
}

internal fun Context.controlTablet(command:TabletCommand):String {
    if(!memoryUnlocked()) return "Unlock your tablet first."
    return try {
        when(command.op) {
            Operation.OPEN -> {
                val launcher=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val key=appKey(command.argument)
                val matches=packageManager.queryIntentActivities(launcher,0).filter {
                    it.activityInfo.exported && appKey(it.loadLabel(packageManager).toString())==key
                }.distinctBy { it.activityInfo.packageName }
                if(matches.size!=1 || key.isBlank()) return "Say the exact app name shown on your tablet."
                val target=matches.single().activityInfo
                val intent=Intent.makeMainActivity(android.content.ComponentName(target.packageName,target.name))
                (TabletAccess.active ?: this).startActivity(intent)
                "Opening ${matches.single().loadLabel(packageManager)}."
            }
            Operation.VOLUME -> {
                val audio=getSystemService(AudioManager::class.java)
                val stream=AudioManager.STREAM_MUSIC
                when(command.argument) {
                    "up" -> audio.adjustStreamVolume(stream,AudioManager.ADJUST_RAISE,AudioManager.FLAG_SHOW_UI)
                    "down" -> audio.adjustStreamVolume(stream,AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI)
                    else -> {
                        val percent=command.argument.toIntOrNull() ?: return "Say a percentage."
                        if(percent !in 0..100) return "Use zero to one hundred percent."
                        audio.setStreamVolume(stream,(audio.getStreamMaxVolume(stream)*percent+50)/100,AudioManager.FLAG_SHOW_UI)
                    }
                }
                "Media volume adjusted."
            }
            else -> TabletAccess.active?.perform(command) ?: SETUP
        }
    } catch (_:RuntimeException) { "Android couldn't complete that action." }
}
