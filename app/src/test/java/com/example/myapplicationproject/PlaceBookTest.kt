package com.example.myapplicationproject

import com.example.myapplicationproject.utils.PlaceBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 每個地點各記自己的位置。換目的地時不能拿到上一個地方的座標。 */
class PlaceBookTest {
    private val school = 23.4697 to 120.4855
    private val office = 25.0478 to 121.5170
    private fun book(vararg places: Pair<String, Pair<Double, Double>>) = places.fold("") { raw, (name, at) -> PlaceBook.put(raw, name, at.first, at.second) }

    @Test fun 每個名稱各有自己的位置_沒選過的就是沒有() {
        val raw = book("學校" to school, "公司" to office)
        assertEquals(school, PlaceBook.get(raw, "學校"))
        assertEquals(office, PlaceBook.get(raw, "公司"))
        assertNull(PlaceBook.get(raw, "朋友家"))
        assertNull(PlaceBook.get("", "學校"))
        assertNull(PlaceBook.get(raw, "  "))
    }

    @Test fun 頭尾空白和大小寫不同還是同一個地方() {
        val raw = book("Office A" to office)
        assertEquals(office, PlaceBook.get(raw, "  office a "))
        assertEquals(school, PlaceBook.get(PlaceBook.put(raw, "OFFICE A", school.first, school.second), "Office A"))
    }

    @Test fun 名稱裡有換行或分隔符號也不會弄亂別的地點() {
        val raw = book("奇怪\t的\n名字" to office, "學校" to school)
        assertEquals(school, PlaceBook.get(raw, "學校"))
        assertEquals(office, PlaceBook.get(raw, "奇怪\t的\n名字"))
    }

    @Test fun 只留最近的三十個_剛存的一定在() {
        val raw = (1..40).fold("") { r, i -> PlaceBook.put(r, "地點$i", i.toDouble(), i.toDouble()) }
        assertNull(PlaceBook.get(raw, "地點10"))
        assertEquals(11.0 to 11.0, PlaceBook.get(raw, "地點11"))
        assertEquals(40.0 to 40.0, PlaceBook.get(raw, "地點40"))
    }

    @Test fun 壞掉的資料略過_其他的照樣讀得到() {
        val raw = "亂七八糟\n1.0\t\n" + book("學校" to school)
        assertEquals(school, PlaceBook.get(raw, "學校"))
    }
}
