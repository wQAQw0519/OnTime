package com.example.myapplicationproject.utils

import com.example.myapplicationproject.R
import com.example.myapplicationproject.utils.WallpaperScene.Mover

/** 每張內建桌布會動的部分。由 tools/draw/export.py 產生，不要手改；要改請改 wall1.py 到 wall8.py 再匯出。 */
internal object WallpaperScenes {
    /** 時間的水流 */
    val timeStream = WallpaperScene(
        floatArrayOf(806f, 340f, 6f, 700f, 372f, 18f, 540f, 392f, 34f, 350f, 440f, 64f, 205f, 545f, 104f, 150f, 715f, 140f, 196f, 905f, 166f, 158f, 1105f, 186f, 62f, 1350f, 208f, 38f, 1650f, 238f, 136f, 1930f, 280f, 420f, 2092f, 318f, 760f, 2122f, 360f, 1150f, 2020f, 420f),
        0.06f, 0.74f,
        listOf(
            Mover(R.drawable.mv_flower_white, 0.13f, 0.35f, 0.425f, 0.5f, false),
            Mover(R.drawable.mv_flower_pink, 0.235f, -0.45f, 0.41f, 0.5f, false),
            Mover(R.drawable.mv_house_blue, 0.3f, -0.12f, 0.27f, 0.459f, false),
            Mover(R.drawable.mv_flower_cream, 0.375f, 0.5f, 0.43f, 0.5f, false),
            Mover(R.drawable.mv_boat_white, 0.425f, -0.35f, 0.31f, 0.5f, false),
            Mover(R.drawable.mv_flower_white, 0.475f, 0.35f, 0.44f, 0.5f, false),
            Mover(R.drawable.mv_fish_pink, 0.515f, -0.2f, 0.36f, 0.5f, true),
            Mover(R.drawable.mv_fish_gold, 0.548f, 0.42f, 0.29f, 0.5f, true),
            Mover(R.drawable.mv_flower_pink, 0.585f, -0.55f, 0.44f, 0.5f, false),
            Mover(R.drawable.mv_house_pink, 0.635f, 0.05f, 0.32f, 0.459f, false),
            Mover(R.drawable.mv_flower_cream, 0.7f, -0.4f, 0.46f, 0.5f, false),
        ),
        WallpaperScene.Strands(16, -0.82f, 0.82f, 0.02f, 0.77f, 0.45f, 2.3f),
        intArrayOf(0xFFF2A900.toInt(), 0xFF6B5FE6.toInt(), 0xFF426AE4.toInt(), 0xFF2C6CE0.toInt(), 0xFF2868DA.toInt(), 0xFF2464D5.toInt(), 0xFF2060D1.toInt(), 0xFF1E5AC8.toInt(), 0xFF1C4AAF.toInt()),
        floatArrayOf(930f, 470f, 56f, 1010f, 930f, 70f, 940f, 1560f, 84f, 620f, 520f, 40f))

    /** 浪的窗口 */
    val waveWindow = WallpaperScene(
        floatArrayOf(884f, 372f, 8f, 968f, 330f, 44f, 1000f, 236f, 96f, 930f, 128f, 158f, 770f, 66f, 208f, 560f, 70f, 246f, 340f, 142f, 282f, 160f, 300f, 306f, 52f, 540f, 312f, 10f, 830f, 318f, 12f, 1150f, 338f, 56f, 1470f, 392f, 176f, 1770f, 470f, 430f, 2020f, 560f, 790f, 2136f, 640f, 1240f, 2110f, 760f),
        0.14f, 0.82f,
        listOf(
            Mover(R.drawable.mv_flower_white, 0.2f, -0.3f, 0.31f, 0.5f, false),
            Mover(R.drawable.mv_fish_gold, 0.3f, -0.1f, 0.25f, 0.5f, true),
            Mover(R.drawable.mv_flower_pink, 0.385f, -0.45f, 0.31f, 0.5f, false),
            Mover(R.drawable.mv_boat_white, 0.46f, -0.3f, 0.26f, 0.5f, false),
            Mover(R.drawable.mv_fish_pink, 0.545f, -0.12f, 0.28f, 0.5f, true),
            Mover(R.drawable.mv_flower_cream, 0.61f, -0.52f, 0.33f, 0.5f, false),
            Mover(R.drawable.mv_fish_coral, 0.685f, 0.05f, 0.28f, 0.5f, true),
            Mover(R.drawable.mv_boat_cream, 0.765f, -0.42f, 0.37f, 0.5f, false),
        ),
        WallpaperScene.Strands(16, -0.42f, 0.86f, 0.08f, 0.84f, 0.5f, 2.3f),
        intArrayOf(0xFF6D5FE6.toInt(), 0xFFA951C1.toInt(), 0xFF346EE4.toInt(), 0xFF2C75DF.toInt(), 0xFF277ED7.toInt(), 0xFF2386D0.toInt(), 0xFF1E8FC9.toInt(), 0xFF1999C1.toInt(), 0xFF1FA8AD.toInt()),
        floatArrayOf(900f, 1476f, 44f, 760f, 1600f, 60f, 1010f, 1650f, 66f))

    /** 鯨魚小鎮 */
    val townWhale = WallpaperScene(
        floatArrayOf(640f, 168f, 34f, 520f, 196f, 62f, 390f, 262f, 104f, 262f, 382f, 158f, 158f, 560f, 214f, 84f, 790f, 262f, 42f, 1050f, 300f, 36f, 1320f, 350f, 132f, 1590f, 440f, 372f, 1820f, 528f, 640f, 1950f, 580f, 890f, 1956f, 548f, 1090f, 1880f, 420f, 1180f, 1820f, 300f),
        0.05f, 0.66f,
        listOf(
            Mover(R.drawable.mv_petal, 0.1f, -1.9f, 0.45f, 0.5f, true),
            Mover(R.drawable.mv_flower_white, 0.175f, -1.55f, 0.31f, 0.5f, false),
            Mover(R.drawable.mv_balloon_gold, 0.25f, -1.42f, 0.2f, 0.2222f, false),
            Mover(R.drawable.mv_petal, 0.32f, -1.26f, 0.4f, 0.5f, true),
            Mover(R.drawable.mv_flower_pink, 0.4f, -1.17f, 0.3f, 0.5f, false),
            Mover(R.drawable.mv_petal, 0.47f, -1.24f, 0.375f, 0.5f, true),
            Mover(R.drawable.mv_balloon_pink, 0.54f, -1.36f, 0.21f, 0.2222f, false),
            Mover(R.drawable.mv_flower_cream, 0.605f, -1.22f, 0.28f, 0.5f, false),
        ),
        WallpaperScene.Strands(9, -1.62f, -1.16f, 0.02f, 0.7f, 0.3f, 1.9f),
        intArrayOf(0xFF3DB691.toInt(), 0xFF2485D1.toInt(), 0xFF316EE4.toInt(), 0xFF4D67E5.toInt(), 0xFF6561E5.toInt(), 0xFF7F5AE3.toInt(), 0xFF9D54CB.toInt(), 0xFFBE4DB1.toInt(), 0xFFE5556C.toInt()),
        floatArrayOf())

    /** 月亮花海 */
    val moonField = WallpaperScene(
        floatArrayOf(1180f, 2160f, 420f, 900f, 2076f, 380f, 600f, 1960f, 330f, 330f, 1800f, 280f, 150f, 1590f, 230f, 66f, 1360f, 190f, 44f, 1130f, 160f, 60f, 900f, 130f, 70f, 660f, 110f, 150f, 400f, 92f, 330f, 190f, 76f, 600f, 84f, 60f, 860f, 100f, 44f, 1090f, 190f, 30f),
        0.16f, 0.985f,
        listOf(
            Mover(R.drawable.mv_petal, 0.2f, -0.5f, 0.36f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.255f, 0.5f, 0.3f, 0.5f, true),
            Mover(R.drawable.mv_flower_white, 0.31f, -0.1f, 0.31f, 0.5f, false),
            Mover(R.drawable.mv_petal, 0.36f, 0.6f, 0.33f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.42f, -0.4f, 0.35f, 0.5f, true),
            Mover(R.drawable.mv_flower_pink, 0.48f, 0.3f, 0.3f, 0.5f, false),
            Mover(R.drawable.mv_petal, 0.54f, -0.5f, 0.36f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.6f, 0.7f, 0.33f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.67f, -0.2f, 0.36f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.74f, 0.8f, 0.35f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.83f, -0.3f, 0.38f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.91f, 1.2f, 0.42f, 0.5f, true),
        ),
        WallpaperScene.Strands(13, -0.9f, 0.9f, 0.12f, 0.7f, 0.35f, 2f),
        intArrayOf(0xFFEE5F4A.toInt(), 0xFFD5489E.toInt(), 0xFFAF50BD.toInt(), 0xFF8958DB.toInt(), 0xFF6561E5.toInt(), 0xFF4469E5.toInt(), 0xFF2B77DD.toInt(), 0xFF1D93C6.toInt(), 0xFF3DB691.toInt()),
        floatArrayOf())

    /** 水上小城 */
    val waterTown = WallpaperScene(
        floatArrayOf(1170f, 160f, 110f, 960f, 236f, 130f, 740f, 286f, 150f, 500f, 346f, 170f, 310f, 460f, 185f, 214f, 660f, 200f, 196f, 920f, 210f, 214f, 1200f, 230f, 290f, 1500f, 270f, 450f, 1770f, 320f, 690f, 1960f, 360f, 960f, 2090f, 400f, 1230f, 2210f, 440f),
        0.02f, 0.72f,
        listOf(
            Mover(R.drawable.mv_fish_coral, 0.095f, 0.15f, 0.36f, 0.5f, true),
            Mover(R.drawable.mv_flower_white, 0.165f, -0.3f, 0.36f, 0.5f, false),
            Mover(R.drawable.mv_boat_white, 0.225f, 0.1f, 0.35f, 0.5f, false),
            Mover(R.drawable.mv_fish_gold, 0.315f, 0.2f, 0.33f, 0.5f, true),
            Mover(R.drawable.mv_flower_pink, 0.385f, -0.35f, 0.37f, 0.5f, false),
            Mover(R.drawable.mv_fish_pink, 0.45f, 0.25f, 0.36f, 0.5f, true),
            Mover(R.drawable.mv_fish_coral, 0.49f, -0.35f, 0.3f, 0.5f, true),
            Mover(R.drawable.mv_boat_cream, 0.555f, 0f, 0.38f, 0.5f, false),
            Mover(R.drawable.mv_flower_cream, 0.61f, 0.5f, 0.39f, 0.5f, false),
            Mover(R.drawable.mv_fish_gold, 0.67f, -0.2f, 0.4f, 0.5f, true),
        ),
        WallpaperScene.Strands(15, -0.86f, 0.86f, 0.02f, 0.74f, 0.5f, 2.1f),
        intArrayOf(0xFF8B58DA.toInt(), 0xFF4769E5.toInt(), 0xFF2F6FE4.toInt(), 0xFF579EE3.toInt(), 0xFF4F95E3.toInt(), 0xFF488DE3.toInt(), 0xFF4185E4.toInt(), 0xFF3779E4.toInt(), 0xFF2C68DA.toInt()),
        floatArrayOf(700f, 560f, 56f, 900f, 760f, 44f, 620f, 1010f, 50f, 960f, 1180f, 60f, 480f, 1330f, 46f, 760f, 1420f, 64f))

    /** 氣球花園 */
    val balloonGarden = WallpaperScene(
        floatArrayOf(860f, 1760f, 120f, 620f, 1640f, 150f, 330f, 1520f, 170f, 130f, 1330f, 170f, 50f, 1060f, 150f, 44f, 760f, 140f, 92f, 500f, 150f, 232f, 318f, 170f, 430f, 214f, 180f, 590f, 84f, 180f, 690f, -110f, 170f, 740f, -330f, 160f),
        0.3f, 0.985f,
        listOf(
            Mover(R.drawable.mv_balloon_lilac, 0.345f, 0.35f, 0.36f, 0.2222f, false),
            Mover(R.drawable.mv_balloon_coral, 0.415f, -0.1f, 0.49f, 0.2222f, false),
            Mover(R.drawable.mv_balloon_mint, 0.495f, 0.3f, 0.42f, 0.2222f, false),
            Mover(R.drawable.mv_balloon_gold, 0.565f, -0.35f, 0.4f, 0.2222f, false),
            Mover(R.drawable.mv_balloon_pink, 0.635f, 0.42f, 0.52f, 0.2222f, false),
            Mover(R.drawable.mv_balloon_blue, 0.71f, -0.1f, 0.55f, 0.2222f, false),
            Mover(R.drawable.mv_balloon_lilac, 0.79f, 0.25f, 0.4f, 0.2222f, false),
        ),
        WallpaperScene.Strands(11, -0.95f, 0.95f, 0.32f, 0.97f, 0.3f, 1.9f),
        intArrayOf(0xFFF29015.toInt(), 0xFFEC5D52.toInt(), 0xFFBB4DB3.toInt(), 0xFF5565E5.toInt(), 0xFF2B76DE.toInt(), 0xFF1C93C6.toInt(), 0xFF24ABA9.toInt(), 0xFF4FBF7F.toInt(), 0xFF4FBF7F.toInt()),
        floatArrayOf())

    /** 藍花小屋 */
    val flowerCottage = WallpaperScene(
        floatArrayOf(822f, 320f, 5f, 712f, 334f, 60f, 562f, 362f, 90f, 400f, 420f, 122f, 256f, 530f, 160f, 152f, 690f, 196f, 92f, 890f, 226f, 66f, 1110f, 254f, 82f, 1340f, 300f, 170f, 1570f, 372f, 350f, 1780f, 460f, 610f, 1930f, 540f, 900f, 2020f, 600f, 1230f, 2070f, 640f),
        0.04f, 0.74f,
        listOf(
            Mover(R.drawable.mv_butterfly_blue, 0.1f, -0.6f, 0.4f, 0.5435f, false),
            Mover(R.drawable.mv_petal_blue, 0.165f, 0.7f, 0.35f, 0.5f, true),
            Mover(R.drawable.mv_butterfly_pink, 0.235f, 0.9f, 0.31f, 0.5333f, false),
            Mover(R.drawable.mv_petal_blue, 0.3f, -0.5f, 0.37f, 0.5f, true),
            Mover(R.drawable.mv_butterfly_gold, 0.375f, 0.5f, 0.3f, 0.5333f, false),
            Mover(R.drawable.mv_petal_blue, 0.44f, 0.95f, 0.35f, 0.5f, true),
            Mover(R.drawable.mv_butterfly_blue, 0.515f, 0.2f, 0.33f, 0.5435f, false),
            Mover(R.drawable.mv_petal_blue, 0.575f, 0.35f, 0.33f, 0.5f, true),
            Mover(R.drawable.mv_butterfly_pink, 0.64f, 0.4f, 0.31f, 0.5333f, false),
            Mover(R.drawable.mv_petal_blue, 0.7f, 0.95f, 0.31f, 0.5f, true),
        ),
        WallpaperScene.Strands(11, 0.55f, 1.35f, 0.04f, 0.74f, 0.3f, 1.9f),
        intArrayOf(0xFF3DB691.toInt(), 0xFF2484D2.toInt(), 0xFF2F6FE4.toInt(), 0xFF4669E5.toInt(), 0xFF5C63E5.toInt(), 0xFF725DE6.toInt(), 0xFF8A58DA.toInt(), 0xFFAA51C0.toInt(), 0xFFE1507D.toInt()),
        floatArrayOf())

    /** 浪花裙擺 */
    val waveSkirt = WallpaperScene(
        floatArrayOf(824f, 222f, 36f, 788f, 252f, 76f, 712f, 286f, 124f, 588f, 326f, 174f, 440f, 386f, 222f, 296f, 494f, 262f, 184f, 646f, 288f, 116f, 846f, 300f, 82f, 1080f, 312f, 96f, 1330f, 350f, 184f, 1570f, 430f, 370f, 1790f, 540f, 640f, 1950f, 640f, 930f, 2040f, 700f, 1250f, 2090f, 740f),
        0.06f, 0.74f,
        listOf(
            Mover(R.drawable.mv_petal, 0.12f, -0.3f, 0.33f, 0.5f, true),
            Mover(R.drawable.mv_flower_white, 0.19f, 0.5f, 0.28f, 0.5f, false),
            Mover(R.drawable.mv_fish_gold, 0.265f, 0.1f, 0.26f, 0.5f, true),
            Mover(R.drawable.mv_petal, 0.33f, 0.95f, 0.33f, 0.5f, true),
            Mover(R.drawable.mv_fish_pink, 0.4f, -0.1f, 0.28f, 0.5f, true),
            Mover(R.drawable.mv_boat_white, 0.475f, 0.3f, 0.26f, 0.5f, false),
            Mover(R.drawable.mv_fish_coral, 0.545f, 0.1f, 0.3f, 0.5f, true),
            Mover(R.drawable.mv_flower_cream, 0.61f, 0.45f, 0.3f, 0.5f, false),
            Mover(R.drawable.mv_boat_cream, 0.685f, 0.05f, 0.28f, 0.5f, false),
        ),
        WallpaperScene.Strands(17, -0.88f, 0.8f, 0.05f, 0.76f, 0.45f, 2f),
        intArrayOf(0xFFEC5D52.toInt(), 0xFF9556D2.toInt(), 0xFF6D5FE6.toInt(), 0xFF5465E5.toInt(), 0xFF3E6BE4.toInt(), 0xFF2D73E0.toInt(), 0xFF2583D3.toInt(), 0xFF1C94C5.toInt(), 0xFF35B398.toInt()),
        floatArrayOf())
}
