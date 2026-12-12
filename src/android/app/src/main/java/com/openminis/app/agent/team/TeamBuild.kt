package com.openminis.app.agent.team

import com.openminis.app.data.team.Team

/**
 * [2026-12-12] Ekip üretiminin **tek dönüş tipi**.
 *
 * ## Neden ayrı dosya
 *
 * Üç katalog var ([TeamTemplateCatalog], [AnayasaOrg] ve tohumlama) ve üçü de
 * "ekip + dürüst uyarı" döndürüyordu. Her biri kendi `Assignment` tipini
 * tanımlayınca `AnayasaOrg` ← `TeamTemplateCatalog` arasında **döngüsel tip
 * bağı** oluşuyordu. Tek tip, tek dosyada: döngü yok.
 *
 * ## `warnings` neden zorunlu
 *
 * Şablon bir ekibi her zaman birebir kuramaz: model havuzu küçük olabilir,
 * kadro eşzamanlı tavanı aşabilir, seçim boş kalabilir. Bunları **söylemek**
 * zorunlu — sessizce kırpmak, kullanıcının "ekip bozuk" demesine yol açıyordu
 * (v3.0 anayasasında 180 üye / 5 tavan = 36 dalga tam bu sınıftı).
 */
data class TeamBuild(
    val team: Team,
    val warnings: List<String>,
)
