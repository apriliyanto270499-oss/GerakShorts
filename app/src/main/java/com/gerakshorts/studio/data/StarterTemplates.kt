package com.gerakshorts.studio.data

object StarterTemplates {

    fun all(): List<VideoProject> = listOf(
        spaceFacts(),
        productivityTips(),
        deepSeaMystery()
    )

    fun emptyProject(): VideoProject = VideoProject(
        title = "Shorts Baru",
        scenes = listOf(
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "HOOK",
                headline = "Tahukah Kamu?",
                narration = "Tulis kalimat pembuka yang bikin penonton berhenti scroll!",
                motionTemplate = MotionTemplate.KINETIC_TYPO,
                palette = AccentPalette.CYAN_VIOLET,
                durationMs = 3500L
            ),
            SceneItem(
                mode = SceneMode.IMAGE_STORY,
                badgeText = "POIN 1",
                headline = "Tambahkan Gambar",
                narration = "Pilih foto dari galeri atau buat gambar AI gratis di editor adegan.",
                cameraMotion = CameraMotion.ZOOM_IN,
                colorFilter = ColorFilter.CINEMATIC,
                palette = AccentPalette.SUNSET,
                visualPrompt = "cinematic futuristic neon city at night vertical 9:16 illustration",
                durationMs = 4500L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "PENUTUP",
                headline = "Follow Untuk Lanjutan",
                narration = "Jangan lupa like dan simpan video ini kalau bermanfaat!",
                motionTemplate = MotionTemplate.GRADIENT_PARTICLES,
                palette = AccentPalette.GOLD,
                durationMs = 3500L
            )
        )
    )

    fun spaceFacts(): VideoProject = VideoProject(
        title = "3 Fakta Gila Luar Angkasa",
        subtitleStyle = SubtitleStyle.KARAOKE_YELLOW,
        subtitlePosition = SubtitlePosition.LOWER,
        scenes = listOf(
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "FAKTA #01",
                headline = "Luar Angkasa Itu Sunyi",
                narration = "Di luar angkasa tidak ada suara sama sekali, bahkan ledakan bintang tidak terdengar.",
                motionTemplate = MotionTemplate.STARFIELD,
                transition = TransitionType.FADE,
                palette = AccentPalette.CYAN_VIOLET,
                visualPrompt = "deep space glowing nebula stars cinematic vertical digital art",
                durationMs = 4500L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "FAKTA #02",
                headline = "1 Hari di Venus > 1 Tahun",
                narration = "Satu kali rotasi planet Venus justru lebih lama daripada waktu mengelilingi matahari.",
                motionTemplate = MotionTemplate.NEON_GRID,
                transition = TransitionType.ZOOM_FADE,
                palette = AccentPalette.SUNSET,
                visualPrompt = "glowing orange planet venus in space dramatic lighting vertical illustration",
                durationMs = 5000L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "TEBAK CEPAT",
                headline = "Berapa Umur Alam Semesta?",
                narration = "Tiga, dua, satu. Sekitar 13,8 miliar tahun lamanya!",
                motionTemplate = MotionTemplate.QUIZ_COUNTDOWN,
                transition = TransitionType.SLIDE_LEFT,
                palette = AccentPalette.GOLD,
                durationMs = 4500L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "LANJUT?",
                headline = "Mau Part 2?",
                narration = "Komentar fakta apa lagi yang paling bikin kamu penasaran!",
                motionTemplate = MotionTemplate.WAVE_ENERGY,
                transition = TransitionType.FADE,
                palette = AccentPalette.ELECTRIC,
                durationMs = 3500L
            )
        )
    )

    fun productivityTips(): VideoProject = VideoProject(
        title = "Aturan 2 Menit Biar Anti Malas",
        subtitleStyle = SubtitleStyle.PILL_BOX,
        subtitlePosition = SubtitlePosition.CENTER,
        scenes = listOf(
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "STOP NUNDA",
                headline = "Sering Malas Mulai?",
                narration = "Kalau kamu sering menunda pekerjaan, coba pakai aturan dua menit ini.",
                motionTemplate = MotionTemplate.KINETIC_TYPO,
                transition = TransitionType.FADE,
                palette = AccentPalette.CRIMSON,
                durationMs = 4000L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "LANGKAH 1",
                headline = "Kerjakan 2 Menit Saja",
                narration = "Jangan pikirkan selesai. Cukup mulai lakukan bagian paling kecil selama dua menit.",
                motionTemplate = MotionTemplate.QUIZ_COUNTDOWN,
                transition = TransitionType.SLIDE_LEFT,
                palette = AccentPalette.EMERALD,
                durationMs = 4500L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "HASILNYA",
                headline = "Otak Jadi Momentum",
                narration = "Begitu sudah mulai, otak otomatis ingin lanjut sampai beres. Simpan biar nggak lupa!",
                motionTemplate = MotionTemplate.GRADIENT_PARTICLES,
                transition = TransitionType.ZOOM_FADE,
                palette = AccentPalette.GOLD,
                durationMs = 4500L
            )
        )
    )

    fun deepSeaMystery(): VideoProject = VideoProject(
        title = "Misteri Laut Dalam 11 KM",
        subtitleStyle = SubtitleStyle.NEON_GLOW,
        subtitlePosition = SubtitlePosition.LOWER,
        scenes = listOf(
            SceneItem(
                mode = SceneMode.IMAGE_STORY,
                badgeText = "MISTERI",
                headline = "Titik Terdalam Bumi",
                narration = "Palung Mariana punya kedalaman hampir sebelas kilometer di bawah permukaan laut.",
                cameraMotion = CameraMotion.ZOOM_IN,
                colorFilter = ColorFilter.COOL,
                transition = TransitionType.FADE,
                palette = AccentPalette.ELECTRIC,
                visualPrompt = "dark deep ocean abyss bioluminescent jellyfish rays of light vertical illustration",
                durationMs = 4500L
            ),
            SceneItem(
                mode = SceneMode.MOTION_GRAPHIC,
                badgeText = "GELAP TOTAL",
                headline = "Cahaya Tak Sampai",
                narration = "Di kedalaman itu matahari benar-benar padam, namun banyak makhluk bercahaya sendiri.",
                motionTemplate = MotionTemplate.WAVE_ENERGY,
                transition = TransitionType.ZOOM_FADE,
                palette = AccentPalette.CYAN_VIOLET,
                durationMs = 4500L
            ),
            SceneItem(
                mode = SceneMode.IMAGE_STORY,
                badgeText = "TEKANAN EKSTREM",
                headline = "1000× Tekanan Udara",
                narration = "Tekanannya setara ratusan mobil menumpuk di satu titik. Berani menyelam ke sana?",
                cameraMotion = CameraMotion.SHAKE,
                colorFilter = ColorFilter.NOIR,
                transition = TransitionType.SLIDE_LEFT,
                palette = AccentPalette.CRIMSON,
                visualPrompt = "deep sea submarine spotlight dramatic underwater abyss vertical comic art",
                durationMs = 4500L
            )
        )
    )
}
