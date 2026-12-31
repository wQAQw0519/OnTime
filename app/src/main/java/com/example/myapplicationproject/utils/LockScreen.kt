package com.example.myapplicationproject.utils

import android.app.KeyguardManager
import android.content.Context

/** 手機現在是不是鎖著。鎖著時，蓋在鎖定畫面上的頁面和通知別人也看得到，所以不寫要去哪裡 */
fun onLockScreen(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
