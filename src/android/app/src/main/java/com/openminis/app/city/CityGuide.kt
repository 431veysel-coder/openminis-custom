// ============================================================================
//  OpenMinis City v5 — 26 · Kılavuz (yol gösteren bölümler, sözlük, SSS)
//  Kural: kılavuz CANLI veridir; ekranda aynı bölümler gezilir, arama yapılır.
//  Her bölüm "ne yaparım, nasıl yaparım, nelere dikkat" sırasıyla yazılır.
// ============================================================================
package com.openminis.app.city

import kotlinx.serialization.Serializable

@Serializable
data class GuideSection(
    val heading: String,
    val body: String,
    val tips: List<String> = emptyList(),
)

@Serializable
data class GuideChapter(
    val id: String,
    val title: String,
    val icon: String,
    val summary: String,
    val sections: List<GuideSection>,
    /** İlgili bölüm id'leri — "sonraki adım" bağlantıları. */
    val related: List<String> = emptyList(),
)

@Serializable
data class GlossaryEntry(val term: String, val definition: String)

@Serializable
data class GuideQuestion(val question: String, val answer: String)

@Serializable
data class GuideHit(
    val chapterId: String,
    val chapterTitle: String,
    val heading: String,
    val snippet: String,
)

object CityGuide {

    /** İlk açılışta gösterilecek 6 adım. */
    val onboarding: List<String> = listOf(
        "1. Haritaya bak: mahalleler, binalar ve odalar tek tuvalde; sürükle = kaydır, iki parmak = yakınlaştır.",
        "2. Bir vatandaşa dokun: avatarı, rolü, enerjisi, bulunduğu oda ve süren işi kartta açılır.",
        "3. Panolar sekmesinde iş kuyruğunu gör; 'Görev Ver' ile rol ve beceriye göre dağıtım yap.",
        "4. Sağlayıcılar sekmesinde modelleri listele, kullanacağın koltukları seç ve üyelere ata.",
        "5. Odalar sekmesinde konsey, tartışma, planlama veya çift beyin odası aç; çoklu model odasında modeller birbirini denetler.",
        "6. Şikayetler sekmesinde üye başvurularını takip et; Ayarlar'da her ayarın yardım metnini oku.",
    )

    val chapters: List<GuideChapter> = listOf(
        GuideChapter(
            id = "baslangic", title = "Başlangıç", icon = "🚀",
            summary = "Şehir nasıl çalışır, ilk 10 dakikada ne yapılır.",
            sections = listOf(
                GuideSection(
                    heading = "Şehir nedir?",
                    body = "Şehir; mahalleler, binalar, odalar, üyeler (vatandaşlar) ve işlerden oluşan canlı bir simülasyondur. Motor saniyede bir adım atar: üyeler odalar arasında yürür, enerji tükenir/toparlanır, işler kuyruktan alınır ve olay defterine yazılır.",
                    tips = listOf("Her değişiklik olay defterine yazılır — geriye dönüp bakabilirsin.", "Simülasyonu duraklatmak veriyi silmez."),
                ),
                GuideSection(
                    heading = "İlk 10 dakika",
                    body = "1) Motor sekmesinden başlat. 2) Haritada bir mahalleye odaklan. 3) Bir vatandaşa dokun. 4) Panolarda iş kuyruğunu gör. 5) Sağlayıcı panosunda model seç. 6) Bir oda açıp konuşma başlat.",
                    tips = listOf("Ekranlar arasında alt sekmelerden geçilir; her sekme tek işe bakar."),
                ),
            ),
            related = listOf("sehir", "uyeler", "gorev"),
        ),
        GuideChapter(
            id = "sehir", title = "Şehirde gezmek", icon = "🗺",
            summary = "Harita, katlar, odalar, ev iş yerleri ve nesne etkileşimleri.",
            sections = listOf(
                GuideSection(
                    heading = "Haritayı sürükle, yakınlaştır",
                    body = "Haritayı parmakla sürükleyerek kaydırırsın; iki parmakla 0.5×–4× arasında yakınlaştırırsın. Başlıktaki kat etiketi (tümü / 0 / 1 / 2) yalnız o katı gösterir. '⤢' kamera sıfırlar.",
                    tips = listOf("Kamera yalnız sen hareket ettirdiğinde kayar — kendiliğinden süzülmez.", "Ekran dışı avatarlar çizilmez (≤400 sınırı)."),
                ),
                GuideSection(
                    heading = "Bir odaya gir: iç mekân",
                    body = "Bir odanın 'İçine Gir' düğmesi ile o odanın nesnelerini görürsün: masa, monitör, kanepe, kahve makinesi, yatak... Her nesnenin yapılabilir EYLEMLERİ vardır (otur, kullan, oku, uyu, temizle...). Nesne üzerinde olmayan eylem çalışmaz.",
                    tips = listOf("Enerji etkisi nesnenin kendi alanında yazar (+2 dinlenme, −1 masa).", "Evlerde oda oda yaşam alanları vardır: giriş, salon, mutfak, yatak odası, banyo, balkon."),
                ),
                GuideSection(
                    heading = "Şehrin yapısı",
                    body = "Mahalleler bloklara, bloklar arsalara (adres + ev tipi) ayrılır. İş yerleri bölümlere (açık ofis, odak kabini, laboratuvar, sunucu odası...) ayrılır; dinlenme noktaları (salon, kafeterya, bahçe, spor, sessiz oda) ayrıca listelenir. Geçişler kapı, merdiven, asansör, köprü, koridor ve acil çıkış türlerindedir.",
                    tips = listOf("Bir geçiş 'kapalı' işaretliyse oradan yol bulunmaz.", "Mahalle adları gerçek bina listesinden türetilir, elle yazılmaz."),
                ),
            ),
            related = listOf("uyeler", "gorev"),
        ),
        GuideChapter(
            id = "uyeler", title = "Üyeler ve avatarlar", icon = "🧑",
            summary = "Her üyenin bir avatarı vardır: ikon, baş harf, renk, durum halkası, takım rozeti.",
            sections = listOf(
                GuideSection(
                    heading = "Avatar nereden gelir?",
                    body = "Avatar üyenin kimliğinden TÜRETİLİR: aynı üye her açılışta aynı renk, aynı şekil ve aynı baş harfleri alır. İkon rol ailesine göre değişir (mühendislik 🛠, güvenlik 🛡, veri 📊, tasarım 🎨...).",
                    tips = listOf("Avatar tablosu ayrı tutulmaz — kaybolmaz, kopyalanmaz.", "Avatar listesinden isim ya da baş harfle arama yapabilirsin."),
                ),
                GuideSection(
                    heading = "Durum halkası ve takım rozeti",
                    body = "Halka durumu söyler: yeşil=aktif, mavi=meşgul, gri=boşta, kırmızı=acil, soluk=çevrimdışı, kahve=izinli. Takımdaki her üye aynı takım armasını (★ ▲ ◆ gibi) taşır.",
                    tips = listOf("Bir üyeye dokununca kart açılır: rol, ekip, oda, enerji, beceriler, süren iş.", "'Odakla' kamerasını o üyenin odasına alır."),
                ),
            ),
            related = listOf("gorev", "odalar"),
        ),
        GuideChapter(
            id = "gorev", title = "Görev ve iş dağıtımı", icon = "📋",
            summary = "Rol, beceri, yük ve enerjiye göre gerekçeli dağıtım.",
            sections = listOf(
                GuideSection(
                    heading = "Dağıtım nasıl yapılır?",
                    body = "Bir iş isteği üç şeyle tanımlanır: gerekli beceriler + asgari seviye, (isteğe bağlı) rol, (isteğe bağlı) ekip. Motor her üyeyi puanlar; uygun olanlar önce, puanı yüksek olan önde gelir. Her adayın yanında gerekçe (reasons) ve engel (blockers) yazılır.",
                    tips = listOf("Rol eşleşmesi +30, aynı ekip +20, her beceri 10 + seviye×5 puan.", "Açık iş başına −10 puan: yük dengelenir.", "Enerji 20 altındaysa üye uygun sayılmaz."),
                ),
                GuideSection(
                    heading = "Çoklu atama ve kaynak çakışması",
                    body = "Bir istekte slots=N ile aynı anda N kişi atanır. Aynı kaynağı (tek sunucu, tek kamera) iki kişi aynı anda kullanacaksa resourceKey verilir — ikinci istek 'kaynak meşgul' diye bekletilir.",
                    tips = listOf("Bağımlılık: dependsOn ile 'bu iş bitmeden başlama' zinciri kurulur.", "Döngü (A→B→A) analiz ekranında ERROR olarak yakalanır."),
                ),
                GuideSection(
                    heading = "İş dağılımı tablosu",
                    body = "Dağılım tablosu her üyenin açık iş sayısını kapasitesiyle karşılaştırır. Kapasiteyi aşan üye 'dolu' görünür; yeni iş en az yüklü uygun üyeye önerilir.",
                    tips = listOf("Bir beceriyi yalnız bir üye tutuyorsa analiz bunu 'tekli' uyarısı olarak verir."),
                ),
            ),
            related = listOf("modeller", "analiz"),
        ),
        GuideChapter(
            id = "odalar", title = "Odalar: Konsey · Tartışma · Planlama · Çift Beyin", icon = "🏛",
            summary = "Her odanın bir protokolü var: kim konuşur, hangi sırayla, karar nasıl çıkar.",
            sections = listOf(
                GuideSection(
                    heading = "Konsey Odası",
                    body = "Başkan ve üyeler konuşur (herkes en az bir kez), sonra oylama yapılır. Yetersayı sağlanınca sentez yazılır ve karar metni olmadan oda kapanmaz. Oylar YES/NO/ABSTAIN; eşitlik 'red' sayılmaz — passed null kalır.",
                    tips = listOf("Yetersayı ayarı: Ayarlar → Odalar → Oy yetersayısı (%).", "Bir koltuk kaydını yalnız bir kez oy verebilir."),
                ),
                GuideSection(
                    heading = "Tartışma Odası",
                    body = "İki taraf vardır: 'olumlu' ve 'olumsuz'. Sırayla savunma yapar, sonra çapraz sorgu (her koltuk en az bir kez) gelir; sentez ve karar metniyle kapanır. İsteğe bağlı bir hakem koltuğu eklenebilir.",
                    tips = listOf("Tartışma odası iki taraf olmadan kurulamaz (doğrulama reddeder)."),
                ),
                GuideSection(
                    heading = "Planlama Odası",
                    body = "Planlayıcı başta olur, inceleme üyeleri çapraz sorgu ile risk ve kapasiteyi sorar. Sentez aşamasında iş planı yazılır; karar metni planın kendisidir.",
                    tips = listOf("Planı çıkan işleri doğrudan görev panosuna istek olarak ekleyebilirsin."),
                ),
                GuideSection(
                    heading = "Çift Beyin Odası",
                    body = "Tam iki koltuk: Öneren öneri sunar, Eleştiren eleştirir, Öneren revize eder. Tur tavanına (maxRounds) kadar döngü sürer; anlaşma sağlanınca ya da tur bitince karar metni yazılır ve oda kapanır.",
                    tips = listOf("Tur tavanı dolduysa karar metni yazılmadan kapanmaz — muhalefet kararda not edilir."),
                ),
            ),
            related = listOf("coklumodel", "analiz"),
        ),
        GuideChapter(
            id = "coklumodel", title = "Çoklu model odası", icon = "🧠",
            summary = "Birden çok modeli seç, hepsine aynı görevi ver; birbirlerini denetlesin, revize etsin, karar versin.",
            sections = listOf(
                GuideSection(
                    heading = "Akış: Taslak → Denetim → Revizyon → Hakem → Karar",
                    body = "1) En az 2 koltuk seç (aynı model iki hesapta iki ayrı koltuk olabilir). 2) Her koltuk görev için taslak verir. 3) Her model DİĞERLERİNİN taslağını denetler: onay / değişiklik / ret + gerekçe (+1..5 puan). 4) Her model gelen denetimlere göre kendi taslağını revize eder. 5) Gerekirse hakem hüküm verir. 6) Ortak karar yazılır ve kapanır.",
                    tips = listOf("Kendi taslağını denetleyemezsin; eksik denetim varsa sonraki faza geçilemez.", "Turlar maxRounds ile sınırlı; hakem ret/revizyon derse yeni tur başlar."),
                ),
                GuideSection(
                    heading = "Kanıt kuralı",
                    body = "Hakem hükmü ve ortak karar ham kanıt (komut çıktısı / dosya satırı) olmadan kabul edilmez. Sayı iddia eden bir metnin kanıtı sayı içermiyorsa kapı reddeder.",
                    tips = listOf("Taslaklarda kanıt isteğe bağlıdır ama 'kanıtsız' işaretlenir; nihai karar kanıtsız olamaz."),
                ),
                GuideSection(
                    heading = "Kullanıcı mesajı",
                    body = "Odaya yazdığın mesaj tüm modellere gider. Konuşma kaydı oturumun içinde tutulur.",
                    tips = listOf("Oturum kapandıktan sonra yeni mesaj kabul edilmez; yeni oturum aç."),
                ),
            ),
            related = listOf("modeller", "odalar"),
        ),
        GuideChapter(
            id = "modeller", title = "Sağlayıcılar ve modeller", icon = "🔌",
            summary = "Tüm modelleri listele, kullanacağın koltukları seç, üyelere ata.",
            sections = listOf(
                GuideSection(
                    heading = "Koltuk nedir?",
                    body = "Koltuk = hesap × model. Aynı model iki farklı hesapta iki ayrı koltuktur (kota ayrı). Model seçmek 'kullanıyorum' demektir; üyeye atamak 'bu işi bu modelle yapar' demektir.",
                    tips = listOf("Seçilmemiş koltuk üyeye atanamaz.", "Hesap kapalıysa atama reddedilir."),
                ),
                GuideSection(
                    heading = "Ölçülmemiş sayı = null",
                    body = "Model kartındaki bağlam penceresi, fiyat, ücretsizlik ve sağlık alanları ölçülmediyse boş görünür ('ölçülmedi'). Bir sayı yazılıyorsa kaynağı da kaydedilir. Üç değerli alanlar: var / yok / bilinmiyor.",
                    tips = listOf("Uyarılar gerçek durumdan çıkar: tek koltukta 3+ üye, kapalı hesap, başarısız yoklama."),
                ),
                GuideSection(
                    heading = "Sağlayıcı özeti",
                    body = "Her sağlayıcı için hesap sayısı, model sayısı, seçili koltuk sayısı ve sağlık durumu özetlenir. Tek sağlayıcıya bağlıysan analiz 'tekli' uyarısı verir.",
                    tips = listOf("Ortam değişkeni ADI saklanır, değeri asla. Anahtar yoksa hesap eklenmez."),
                ),
            ),
            related = listOf("eszamanlilik", "ayarlar"),
        ),
        GuideChapter(
            id = "eszamanlilik", title = "Eşzamanlılık", icon = "⚡",
            summary = "Aynı anda kaç üye çalışsın; artırınca bekleyen hemen başlar, azaltınca çalışan kesilmez.",
            sections = listOf(
                GuideSection(
                    heading = "Tavanlar",
                    body = "Dört tavan vardır: toplam eşzamanlı üye (1..32), ekip başına, sağlayıcı başına ve kuyruk uzunluğu. Sıra FIFO / öncelik / en kısa önce olabilir.",
                    tips = listOf("Tavanı artırınca kuyruktaki uygun işler HEMEN kabul edilir.", "Tavanı azaltınca çalışan iş KESİLMEZ; yeni iş kuyruğa girer."),
                ),
                GuideSection(
                    heading = "Neden çalışan kesilmiyor?",
                    body = "Yarım iş bırakmamak için azaltma yalnız yeni girişi durdurur. Etki cümlesi bunu açıkça yazar: 'çalışan 10 tur KESİLMEZ; 2 tur bitene kadar yeni giriş yok'.",
                    tips = listOf("Aralık dışı değer reddedilir, kırpılmaz."),
                ),
            ),
            related = listOf("ayarlar"),
        ),
        GuideChapter(
            id = "sikayet", title = "Şikayet masası", icon = "📮",
            summary = "Üyelerin şikayet başvurusu: başlık, ayrıntı, kategori, önem; triyajdan çözüme zaman çizelgesi.",
            sections = listOf(
                GuideSection(
                    heading = "Başvuru → Triyaj → Atama → İnceleme → Çözüm",
                    body = "Her adım kayıt altına alınır (kim, ne zaman, ne yazdı). Durum geçişi tablosu dışına çıkılamaz. Çözüm veya ret gerekçesi boş olamaz.",
                    tips = listOf("Başlık ya da ayrıntı boşsa başvuru reddedilir.", "Hedef süreyi aşan açık şikayet 'gecikmiş' sayılır ve analizde uyarı alır."),
                ),
                GuideSection(
                    heading = "Kategoriler ve önem",
                    body = "Kategori: iş yükü, davranış, araç arızası, model kalitesi, güvenlik, ortam, süreç, diğer. Önem: düşük / orta / yüksek / kritik. Kritik ve açık olan şikayet her zaman uyarı üretir.",
                    tips = listOf("İstatistikler: açık sayısı, kategori ve önem dağılımı, ortalama kapanma süresi (kapanan yoksa boş)."),
                ),
            ),
            related = listOf("analiz", "ayarlar"),
        ),
        GuideChapter(
            id = "ayarlar", title = "Ayarlar", icon = "⚙",
            summary = "11 bölüm, her ayarın başlığı, yardımı, türü, aralığı ve varsayılanı var.",
            sections = listOf(
                GuideSection(
                    heading = "Bölümler",
                    body = "Genel · Şehir · Simülasyon · Üyeler · Modeller · Eşzamanlılık · Odalar · Şikayetler · Bildirim · Veri · Gelişmiş. Arama kutusuna anahtar, başlık ya da yardım metni yazabilirsin.",
                    tips = listOf("Geçersiz değer reddedilir ve neden yazılır; sessiz kırpma yok.", "Değiştirilen ayarlar 'değişti' işaretiyle listelenir; varsayılana tek tıkla dönülür."),
                ),
                GuideSection(
                    heading = "Türler",
                    body = "Açık/kapalı (boolean), tam sayı (min–max), ondalık, metin, seçenekli liste ve süre (saniye). Süre yazarken birim saniyedir (ör. 48 saat = 172800).",
                    tips = listOf("Ayar şeması kendini denetler: tekrarlanan anahtar, boş yardım, aralık dışı varsayılan yakalanır."),
                ),
            ),
            related = listOf("eszamanlilik", "analiz"),
        ),
        GuideChapter(
            id = "analiz", title = "Analiz ve denetim", icon = "🔍",
            summary = "Eksik, yanlış, hata, çakışma, uyum, bağımlılık, bağımsızlık, paralel, karşılıklı, tekli, çoklu.",
            sections = listOf(
                GuideSection(
                    heading = "12 bulgu türü",
                    body = "MISSING eksik; WRONG yanlış değer; ERROR bozuk referans; CONFLICT çakışma; COMPATIBLE/INCOMPATIBLE uyum; DEPENDENCY bağımlılık; INDEPENDENCE bağımsızlık; PARALLEL paralel kapasite; MUTUAL karşılıklı paylaşım; SINGLE tek nokta; MULTIPLE çoklu seçenek.",
                    tips = listOf("ERROR varsa rapor 'GEÇMEDİ' der; uyarılar bilgi amaçlıdır.", "Her bulgu hangi kayıt ve hangi değerden çıktığını söyler."),
                ),
                GuideSection(
                    heading = "Görev grafiği",
                    body = "İş isteklerinin bağımlılıkları (dependsOn) tek yönlü grafiğe dönüşür: döngü ERROR, bağımsız gruplar PARALEL/INDEPENDENCE olarak raporlanır, en uzun zincir 'bağımlılık derinliği' olur.",
                    tips = listOf("Aynı resourceKey'i paylaşan işler bağımsız gruplarda aynı gruba konmaz."),
                ),
            ),
            related = listOf("gorev", "modeller"),
        ),
        GuideChapter(
            id = "sorun", title = "Sorun giderme", icon = "🧰",
            summary = "Sık görülen durumlar ve tek bakışta çözümleri.",
            sections = listOf(
                GuideSection(
                    heading = "Motor durdu / iş üretilmiyor",
                    body = "Önce Motor sekmesinden durumu gör: duraklatılmış mı, bütçe tavanı mı aşılmış, kuyrukta iş var mı? Boştaki vatandaş yoksa üretilmiş iş dağıtılmaz. Enerji 20 altındaysa dinlenmeye alınır.",
                    tips = listOf("Bütçe aşımı ekibin kendisini duraklatır; Ayarlar → Simülasyon → otomatik duraklat kapatılabilir."),
                ),
                GuideSection(
                    heading = "Üyeye iş atanamıyor",
                    body = "Analiz → iş dağıtımı: adayların engellerine bak. En sık nedenler: beceri seviyesi düşük, rol uyuşmuyor, yük tavanında, enerji düşük, çevrimdışı. Neden listenin başında yazılıdır.",
                    tips = listOf("Aynı beceride ikinci bir üye yetiştirmek 'tekli' uyarısını da kapatır."),
                ),
                GuideSection(
                    heading = "Model seçilemiyor / atanamıyor",
                    body = "Hesap ve model aynı sağlayıcıda olmalı; hesap açık olmalı; model önce seçilmeli. Hata mesajı hangi adımın eksik olduğunu söyler.",
                    tips = listOf("Aynı hesapta çok üye varsa uyarı çıkar — ikinci hesap açıp ayrı koltuk yap."),
                ),
            ),
            related = listOf("baslangic", "ayarlar"),
        ),
    )

    val glossary: List<GlossaryEntry> = listOf(
        GlossaryEntry("Harita (CityMap)", "Şehrin tek gerçek haritası: mahalle, bina, oda, güzergah, bölge."),
        GlossaryEntry("Oda (Room)", "Haritadaki en küçük mekân birimi; kat, kapasite, tip ve nesneleri vardır."),
        GlossaryEntry("Koltuk (Seat)", "Hesap × model çifti. Kota ve kaynak ayrıdır."),
        GlossaryEntry("Vatandaş (Citizen)", "Şehirde yaşayan/çalışan üye. Avatarı, rolü, becerileri, enerjisi olur."),
        GlossaryEntry("Rol", "Yetki ve öncelikli bölge kümesi; görev dağıtımında puan etkisi vardır."),
        GlossaryEntry("Beceri (Skill)", "Bir işi yapabilme yetkinliği; seviyesi NOVICE..MASTER arasındadır."),
        GlossaryEntry("İş (WorkItem)", "Panodaki iş kaydı: QUEUED→ASSIGNED→IN_PROGRESS→REVIEW→DONE (veya BLOCKED)."),
        GlossaryEntry("Kanıt (Evidence)", "Bir iddianın ham dayanağı: komut çıktısı, dosya satırı, model yanıtı."),
        GlossaryEntry("Kanıt kapısı", "Ham kanıtı olmayan veya sayı iddiası kanıtsız sonucu reddeden denetim."),
        GlossaryEntry("Koltuk kotası", "Bir koltukta aynı anda kaç üye çalışabilir; fazlası uyarı üretir."),
        GlossaryEntry("Oda protokolü", "Odada faz sırası, konuşmacı hakkı ve karar kuralı."),
        GlossaryEntry("Çift beyin", "İki koltuklu döngü: öneri → eleştiri → revizyon → karar."),
        GlossaryEntry("Çoklu model odası", "N modelin aynı görevi yaptığı, birbirini denetlediği ve ortak karara vardığı oda."),
        GlossaryEntry("Kuyruk kapısı", "Tavanlara göre işlerin hemen kabulü veya bekletilmesi."),
        GlossaryEntry("Eşzamanlılık tavanı", "Aynı anda çalışabilecek en fazla tur sayısı (1..32)."),
        GlossaryEntry("Tekli nokta (SINGLE)", "Yalnız bir kişi/kaynağa bağlı olan kritik şey; kesintide iş durur."),
        GlossaryEntry("Bağımsız grup", "Birbirine bağımlı olmayan ve kaynak paylaşmayan iş kümesi."),
        GlossaryEntry("Şikayet masası", "Üye başvurusunu zaman çizelgesiyle yöneten kayıt defteri."),
        GlossaryEntry("Ölçülmedi (null)", "Değer bilinmiyor demektir; 0 bir ölçümdür, null değildir."),
    )

    val faq: List<GuideQuestion> = listOf(
        GuideQuestion("Avatarı olmayan üye olur mu?", "Olmaz. Avatar kimlikten türetilir; her vatandaşın bir avatarı vardır ve liste üretilirken kaçmaz."),
        GuideQuestion("Üyeler birbirini denetleyebilir mi?", "Evet. Çoklu model odasında her model diğerlerinin taslağını puanlı ve gerekçeli denetler; takımda ise ortak beceri paylaşan çiftler 'karşılıklı' olarak raporlanır."),
        GuideQuestion("Neden aynı model iki koltuk?", "İki hesap iki ayrı kotadır. Aynı modeli iki hesapta seçmek ayrı koltuk açar."),
        GuideQuestion("Tavanı azaltınca çalışan iş kesilir mi?", "Hayır. Yalnız yeni giriş durur; çalışan turlar biter."),
        GuideQuestion("Kanıtsız karar yazılabilir mi?", "Hayır. Hakem hükmü ve ortak karar ham kanıt ister; taslaklar kanıtsızsa 'kanıtsız' işaretlenir."),
        GuideQuestion("Şikayet çözmeden kapanabilir mi?", "Hayır. RESOLVED için çözüm metni, REJECTED için gerekçe zorunludur."),
        GuideQuestion("Ayar değeri sınırı aşarsa ne olur?", "Değer reddedilir ve neden yazılır; sessizce kırpılmaz."),
        GuideQuestion("Analiz 'GEÇTİ' ne demek?", "ERROR öneminde bulgu yok demek. WARN ve INFO bulgular inceleme içindir."),
        GuideQuestion("Bir odadaki nesneyle her şeyi yapabilir miyim?", "Hayır. Nesnenin izinli eylem listesi vardır; listede olmayan eylem 'eylem bu nesnede yok' diye reddedilir."),
        GuideQuestion("Değer ölçülmediyse ekranda ne görünür?", "'ölçülmedi' yazar; 0 yazılmaz. Null ile 0 karıştırılmaz."),
    )

    fun chapter(id: String): GuideChapter? = chapters.firstOrNull { it.id == id }

    fun sectionCount(): Int = chapters.sumOf { it.sections.size }

    /** Başlık, özet, gövde, ipucu ve sözlük üzerinde basit arama. */
    fun search(query: String): List<GuideHit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<GuideHit>()
        chapters.forEach { ch ->
            ch.sections.forEach { sec ->
                val hay = "${ch.title} ${ch.summary} ${sec.heading} ${sec.body} ${sec.tips.joinToString(" ")}".lowercase()
                if (hay.contains(q)) {
                    hits += GuideHit(ch.id, ch.title, sec.heading, sec.body.take(140) + if (sec.body.length > 140) "…" else "")
                }
            }
        }
        glossary.filter { it.term.lowercase().contains(q) || it.definition.lowercase().contains(q) }.forEach { g ->
            hits += GuideHit("sozluk", "Sözlük", g.term, g.definition)
        }
        return hits
    }

    /** Kılavuzun kendisi tutarlı mı? (kapı bunu koşar) */
    fun validate(): List<String> {
        val bad = mutableListOf<String>()
        val ids = chapters.map { it.id }
        val dup = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (dup.isNotEmpty()) bad += "tekrarlanan bölüm id: ${dup.joinToString(",")}"
        chapters.forEach { ch ->
            if (ch.title.isBlank()) bad += "${ch.id}: başlık boş"
            if (ch.summary.isBlank()) bad += "${ch.id}: özet boş"
            if (ch.sections.isEmpty()) bad += "${ch.id}: içerik bölümü yok"
            ch.sections.forEach { s ->
                if (s.heading.isBlank()) bad += "${ch.id}: alt başlık boş"
                if (s.body.isBlank()) bad += "${ch.id}/${s.heading}: gövde boş"
            }
            ch.related.forEach { r -> if (r !in ids) bad += "${ch.id}: ilgili bölüm yok: $r" }
        }
        glossary.forEach { g -> if (g.term.isBlank() || g.definition.isBlank()) bad += "sözlük girdisi boş" }
        faq.forEach { q -> if (q.question.isBlank() || q.answer.isBlank()) bad += "SSS girdisi boş" }
        if (onboarding.isEmpty()) bad += "ilk açılış adımları boş"
        return bad
    }
}
