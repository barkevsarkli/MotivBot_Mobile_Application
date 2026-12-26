package com.motivbot.app.domain

import com.motivbot.app.core.AppLanguage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** Why a result holds backup messages. [rawValue] is the `backup_reason` column of the study sheet. */
@Serializable
enum class BackupReason(val rawValue: String) {
    @SerialName("offline")
    Offline("offline"),

    @SerialName("network")
    Network("network"),

    @SerialName("service_starting")
    ServiceStarting("service_starting"),

    @SerialName("service_busy")
    ServiceBusy("service_busy"),

    @SerialName("quota")
    Quota("quota"),

    @SerialName("server_error")
    ServerError("server_error"),
}

/**
 * Messages shown when the model cannot be reached. There are no model scores then, so the group comes from
 * the questionnaire totals the app calculates itself, and one message per category is picked at random
 * within that group.
 *
 * DRAFT: the texts were written for this app (they quote nobody) and still need a review
 * by native speakers of both languages. `docs/backup-messages.md` lists them for the reviewers;
 * `BackupMessagesTest` keeps that file in step with this one.
 */
object BackupMessages {

    enum class Group {
        /** Any thoughts of self-harm (PHQ-9 item 9): gentle messages only. */
        Safety,
        LowMood,
        Anxiety,
        LowSelfEsteem,
        DoingWell,
    }

    data class Text(val turkish: String, val persian: String) {
        operator fun get(language: AppLanguage): String = when (language) {
            AppLanguage.Turkish -> turkish
            AppLanguage.Persian -> persian
        }
    }

    // Common screening cutoffs. They only sort the messages; they are not a diagnosis.
    const val PHQ9_CUTOFF = 10
    const val GAD7_CUTOFF = 10
    const val RSES_LOW_BELOW = 15

    /** The first rule that applies wins. */
    fun group(selfHarmItem: Int, phq9Total: Int, gad7Total: Int, rsesTotal: Int): Group = when {
        selfHarmItem > 0 -> Group.Safety
        phq9Total >= PHQ9_CUTOFF -> Group.LowMood
        gad7Total >= GAD7_CUTOFF -> Group.Anxiety
        rsesTotal < RSES_LOW_BELOW -> Group.LowSelfEsteem
        else -> Group.DoingWell
    }

    /** One random message per category for [group]. Without emotions or message scores: nothing was estimated. */
    fun prediction(group: Group, language: AppLanguage, reason: BackupReason, random: Random): PredictionResponse =
        PredictionResponse(
            emotions = emptyMap(),
            messages = texts.getValue(group).map { (category, options) ->
                PredictionResponse.Message(text = options.random(random)[language], category = category, score = null)
            },
            backupReason = reason,
        )

    // The pipeline's category names, see MessageCategoryStyle.of.
    private const val VALIDATION = "Emotional Validation"
    private const val REFRAMING = "Cognitive Reframing"
    private const val ACTION = "Action-Oriented Encouragement"

    /** Five texts for each group and category, 75 in all. */
    val texts: Map<Group, Map<String, List<Text>>> = mapOf(
        Group.Safety to mapOf(
            VALIDATION to listOf(
                Text("Şu an taşıdığınız yük çok ağır olabilir. Bunu tek başınıza taşımak zorunda değilsiniz.", "شاید باری که اکنون بر دوش دارید بسیار سنگین باشد. مجبور نیستید آن را تنها به دوش بکشید."),
                Text("Acınız gerçek ve ciddiye alınmayı hak ediyor.", "رنج شما واقعی است و سزاوار آن است که جدی گرفته شود."),
                Text("Bu kadar zorlanmanız bir zayıflık ya da suç değil.", "این‌که این‌قدر به شما سخت می‌گذرد، نه ضعف است و نه تقصیر شما."),
                Text("Hissettiklerinizi paylaşmak kolay değildir. Bunu burada ifade etmeniz önemli.", "در میان گذاشتن احساسات آسان نیست. این‌که آن را این‌جا بیان کردید مهم است."),
                Text("Çok yorulmuş olabilirsiniz. Desteği ve şefkati hak ediyorsunuz.", "شاید بسیار خسته شده باشید. شما سزاوار حمایت و مهربانی هستید."),
            ),
            REFRAMING to listOf(
                Text("Çok zor anlarda çıkış yolu görünmeyebilir. Bir başkası, sizin şu an göremediğiniz bir desteği görmenize yardım edebilir.", "در لحظه‌های بسیار سخت ممکن است راهی به چشم نیاید. شاید کسی دیگر کمک کند حمایتی را ببینید که اکنون نمی‌بینید."),
                Text("Yoğun duygular zamanla değişebilir. Şu an yalnızca bu anı güvende geçirmeniz yeterli.", "احساسات شدید می‌توانند با گذشت زمان تغییر کنند. اکنون همین کافی است که این لحظه را در امنیت بگذرانید."),
                Text("Yardım istemek başkalarına yük olmak değildir. İnsanlar birbirine böyle destek olur.", "کمک خواستن به معنای سربار بودن نیست. آدم‌ها همین‌گونه از یکدیگر حمایت می‌کنند."),
                Text("Aklınızdan geçen düşünceler ne kadar güçlü olursa olsun, onları tek başınıza çözmeniz gerekmiyor.", "افکاری که از ذهنتان می‌گذرند هر چقدر هم نیرومند باشند، لازم نیست به‌تنهایی از پس آن‌ها برآیید."),
                Text("Bugün her şeye bir cevap bulmanız gerekmiyor. Birinin yanınızda olması da bir başlangıçtır.", "لازم نیست امروز برای همه‌چیز پاسخی پیدا کنید. بودن کسی در کنارتان هم یک آغاز است."),
            ),
            ACTION to listOf(
                Text("Şimdi güvendiğiniz birine yazın ya da onu arayın: “Zor bir andayım, yanımda olur musun?”", "همین حالا به کسی که به او اعتماد دارید پیام بدهید یا زنگ بزنید: «حالم خوب نیست، می‌توانی کنارم باشی؟»"),
                Text("Mümkünse şu an yalnız kalmayın. Güvendiğiniz birinin yanına gidin ya da onu yanınıza çağırın.", "اگر ممکن است اکنون تنها نمانید. نزد کسی که به او اعتماد دارید بروید یا از او بخواهید پیش شما بیاید."),
                Text("Bugün bir ruh sağlığı uzmanına ya da doktora ulaşın ve aklınızdan geçenleri açıkça anlatın.", "امروز با یک متخصص سلامت روان یا پزشک تماس بگیرید و آنچه را از ذهنتان می‌گذرد آشکارا بگویید."),
                Text("Kendinizi güvende hissetmiyorsanız beklemeyin; hemen acil yardım hattını arayın.", "اگر احساس امنیت نمی‌کنید، منتظر نمانید و همین حالا با اورژانس تماس بگیرید."),
                Text("Kendinizi daha güvende hissettiğiniz bir yere geçin ve oradan güvendiğiniz birine haber verin.", "به جایی بروید که در آن احساس امنیت بیشتری دارید و از آن‌جا به کسی که به او اعتماد دارید خبر دهید."),
            ),
        ),
        Group.LowMood to mapOf(
            VALIDATION to listOf(
                Text("Bugün her şey ağır geliyorsa bu tembellik değildir. Zor bir dönemden geçiyor olabilirsiniz.", "اگر امروز همه‌چیز سنگین به نظر می‌رسد، این تنبلی نیست. شاید دوران سختی را می‌گذرانید."),
                Text("Üzgün olmak için kimseye sebep göstermek zorunda değilsiniz.", "برای غمگین بودن لازم نیست به کسی دلیل بدهید."),
                Text("Enerjinizin az olduğu günlerde daha yavaş olmanız anlaşılır bir şey.", "در روزهایی که انرژی کمی دارید، قابل درک است که آهسته‌تر پیش بروید."),
                Text("Eskiden keyif veren şeylerin şimdi keyif vermemesi üzücü olabilir. Bu duyguda yalnız değilsiniz.", "این‌که چیزهایی که پیش‌تر لذت‌بخش بودند دیگر لذتی ندارند، می‌تواند غم‌انگیز باشد. در این احساس تنها نیستید."),
                Text("Güçlü görünmek zorunda değilsiniz. Yorulduğunuzu söyleyebilirsiniz.", "مجبور نیستید قوی به نظر برسید. می‌توانید بگویید که خسته شده‌اید."),
            ),
            REFRAMING to listOf(
                Text("Zor bir gün, zor bir hayat demek değildir.", "یک روز سخت به معنای یک زندگی سخت نیست."),
                Text("Moralimiz düşükken zihnimiz iyi olanı gözden kaçırabilir. Göremediğiniz şey, yok demek değildir.", "وقتی دلمان گرفته است، ذهن ممکن است چیزهای خوب را نبیند. ندیدنِ چیزی به معنای نبودنِ آن نیست."),
                Text("Bugün az şey yapabildiyseniz, bu değerinizin azaldığını göstermez.", "اگر امروز کار کمی از شما برآمد، از ارزش شما چیزی کم نشده است."),
                Text("İyileşme düz bir çizgi değildir. Geri adım gibi görünen günler de yolun parçasıdır.", "بهبود یک خط راست نیست. روزهایی که مانند عقب‌گرد به نظر می‌رسند هم بخشی از راه‌اند."),
                Text("“Hep böyle kalacak” bir duygunun sesi olabilir; geleceğin kesin bilgisi değildir.", "«همیشه همین‌طور می‌ماند» شاید صدای یک احساس باشد، نه خبری قطعی از آینده."),
            ),
            ACTION to listOf(
                Text("Bugün için tek bir küçük iş seçin: perdeyi açmak, bir bardak su içmek ya da yüzünüzü yıkamak.", "برای امروز تنها یک کار کوچک انتخاب کنید: کنار زدن پرده، نوشیدن یک لیوان آب یا شستن صورت."),
                Text("Beş dakikalığına dışarı çıkın ya da pencerenin önünde durun. İsterseniz sonra devam edersiniz.", "پنج دقیقه بیرون بروید یا کنار پنجره بایستید. اگر خواستید، بعد ادامه می‌دهید."),
                Text("Sevdiğiniz birine kısa bir “Nasılsın?” mesajı gönderin.", "به کسی که دوستش دارید یک پیام کوتاه بفرستید: «حالت چطور است؟»"),
                Text("Bir işi en küçük parçasına bölün ve yalnızca ilk parçayı yapın.", "یک کار را به کوچک‌ترین بخش‌هایش تقسیم کنید و فقط بخش اول را انجام دهید."),
                Text("Bu hisler sürüyorsa bir uzmandan randevu almak bugün atabileceğiniz güçlü bir adımdır.", "اگر این احساس‌ها ادامه دارند، گرفتن وقت از یک متخصص گام ارزشمندی است که می‌توانید امروز بردارید."),
            ),
        ),
        Group.Anxiety to mapOf(
            VALIDATION to listOf(
                Text("Sürekli tetikte olmak insanı yorar. Yorgun hissetmeniz çok anlaşılır.", "همیشه گوش‌به‌زنگ بودن آدم را خسته می‌کند. کاملاً قابل درک است که احساس خستگی کنید."),
                Text("Kaygılanmanız, sizin için önemli bir şey olduğunu gösterebilir.", "نگرانی شما شاید نشان دهد چیزی برایتان اهمیت دارد."),
                Text("Belirsizlik karşısında huzursuz olmak insani bir duygudur.", "بی‌قراری در برابر نامعلوم‌ها احساسی انسانی است."),
                Text("Zihniniz susmak bilmiyorsa bu sizin hatanız değil.", "اگر ذهنتان آرام نمی‌گیرد، تقصیر شما نیست."),
                Text("Endişeniz başkalarına küçük görünse de size ne kadar ağır geldiği önemlidir.", "حتی اگر نگرانی شما در چشم دیگران کوچک باشد، مهم این است که برای شما چقدر سنگین است."),
            ),
            REFRAMING to listOf(
                Text("Bir ihtimali düşünmek, onun gerçekleşeceği anlamına gelmez.", "فکر کردن به یک احتمال به این معنا نیست که رخ خواهد داد."),
                Text("Her sorunun cevabını bugün bilmeniz gerekmiyor. Yalnızca sıradaki adımı bilmek de yeterli olabilir.", "لازم نیست امروز پاسخ همهٔ پرسش‌ها را بدانید. شاید دانستن گام بعدی کافی باشد."),
                Text("Kaygı bir alarm gibidir: Çalması, mutlaka tehlike olduğu anlamına gelmez.", "اضطراب مانند زنگ هشدار است: به صدا درآمدنش همیشه به معنای وجود خطر نیست."),
                Text("Daha önce de sizi endişelendiren günler oldu ve bugüne geldiniz.", "پیش از این هم روزهای نگران‌کننده‌ای داشته‌اید و تا امروز پیش آمده‌اید."),
                Text("Her şeyi kontrol edemezsiniz; ama küçük bir şeye bugün siz karar verebilirsiniz.", "نمی‌توانید همه‌چیز را در اختیار داشته باشید، اما امروز می‌توانید دربارهٔ یک چیز کوچک تصمیم بگیرید."),
            ),
            ACTION to listOf(
                Text("Nefesinizi zorlamadan yavaşlatın ve verirken biraz daha uzun tutun. Bunu birkaç kez tekrarlayın.", "بدون فشار آوردن به خود، آهسته‌تر نفس بکشید و بازدم را کمی طولانی‌تر کنید. چند بار تکرار کنید."),
                Text("Çevrenizde gördüğünüz beş şeyi sayın. Dikkatinizi yavaşça bulunduğunuz ana getirin.", "پنج چیزی را که در اطرافتان می‌بینید نام ببرید. توجهتان را آرام به همین لحظه بیاورید."),
                Text("Endişenizi bir kâğıda yazın. Yanına bugün yapabileceğiniz tek bir şeyi ekleyin.", "نگرانی خود را روی کاغذ بنویسید. کنارش یک کار را که امروز از شما برمی‌آید اضافه کنید."),
                Text("Omuzlarınızı gevşetin, ayaklarınızın yere bastığını hissedin ve bir dakika öyle kalın.", "شانه‌هایتان را رها کنید، تماس پاهایتان با زمین را حس کنید و یک دقیقه همان‌طور بمانید."),
                Text("Haberlere ve bildirimlere kısa bir ara verin. On dakika bile iyi gelebilir.", "از خبرها و اعلان‌ها کمی فاصله بگیرید. حتی ده دقیقه هم شاید حالتان را بهتر کند."),
            ),
        ),
        Group.LowSelfEsteem to mapOf(
            VALIDATION to listOf(
                Text("Kendinizi yetersiz hissetmek can yakar. Bu duyguyu yaşayan yalnız siz değilsiniz.", "احساس کافی نبودن دردناک است. تنها شما نیستید که این احساس را دارید."),
                Text("Kendinize karşı sert olmaya alışmış olabilirsiniz. Bu alışkanlık yorucudur.", "شاید عادت کرده‌اید به خودتان سخت بگیرید. این عادت خسته‌کننده است."),
                Text("Başkalarıyla kendinizi kıyaslayıp üzülmeniz anlaşılır. Birçok insan bunu yaşar.", "قابل درک است که از مقایسهٔ خود با دیگران غمگین شوید. بسیاری از آدم‌ها این را تجربه می‌کنند."),
                Text("Görülmediğinizi hissettiğinizde kırılmanız çok doğal.", "وقتی احساس می‌کنید دیده نمی‌شوید، رنجیدن کاملاً طبیعی است."),
                Text("Kendinizden şüphe ettiğiniz günlerde de saygıyı hak ediyorsunuz.", "حتی در روزهایی که به خودتان شک دارید، سزاوار احترام هستید."),
            ),
            REFRAMING to listOf(
                Text("Bir hata yaptığınız bir şeydir; olduğunuz kişi değildir.", "اشتباه کاری است که انجام داده‌اید، نه کسی که هستید."),
                Text("Değerinizi her gün yeniden kanıtlamanız gerekmiyor.", "لازم نیست هر روز ارزش خود را از نو ثابت کنید."),
                Text("Başkalarının en iyi anlarını kendi en zor anlarınızla kıyaslıyor olabilirsiniz.", "شاید بهترین لحظه‌های دیگران را با سخت‌ترین لحظه‌های خودتان مقایسه می‌کنید."),
                Text("İçinizdeki eleştirel ses yüksek olabilir; bu, haklı olduğu anlamına gelmez.", "صدای سرزنشگر درون شما شاید بلند باشد، اما این به معنای درست بودنش نیست."),
                Text("Mükemmel olmadan da sevilebilir, öğrenebilir ve ilerleyebilirsiniz.", "بدون کامل بودن هم می‌توانید دوست داشته شوید، یاد بگیرید و پیش بروید."),
            ),
            ACTION to listOf(
                Text("Bir arkadaşınız aynı durumda olsaydı ona ne derdiniz? O cümleyi bugün kendinize söyleyin.", "اگر دوستی در همین وضعیت بود به او چه می‌گفتید؟ امروز همان جمله را به خودتان بگویید."),
                Text("Bugün yaptığınız bir şeyi yazın, küçük de olsa. Emeğinizi görünür kılın.", "یک کاری را که امروز انجام داده‌اید بنویسید، حتی اگر کوچک باشد. بگذارید تلاشتان دیده شود."),
                Text("Size iltifat edildiğinde bugün yalnızca “Teşekkür ederim” demeyi deneyin.", "اگر امروز کسی از شما تعریف کرد، فقط بگویید «ممنونم»."),
                Text("İyi yaptığınız küçük bir işi seçin ve bugün ona on dakika ayırın.", "کار کوچکی را که در آن خوب هستید انتخاب کنید و امروز ده دقیقه به آن بپردازید."),
                Text("Yanında kendiniz olabildiğiniz birine bugün biraz zaman ayırın.", "امروز کمی وقت بگذارید برای کسی که کنارش می‌توانید خودتان باشید."),
            ),
        ),
        Group.DoingWell to mapOf(
            VALIDATION to listOf(
                Text("Kendinize zaman ayırıp nasıl olduğunuza baktınız. Bu değerli bir alışkanlık.", "برای خودتان وقت گذاشتید و به حال خود نگاه کردید. این عادت ارزشمندی است."),
                Text("İyi hissettiğiniz anların tadını çıkarmak hakkınız.", "حق شماست که از لحظه‌های خوبتان لذت ببرید."),
                Text("Her gününüz kusursuz geçmek zorunda değil. Bugünü olduğu gibi kabul edebilirsiniz.", "لازم نیست هر روزتان بی‌نقص باشد. می‌توانید امروز را همان‌گونه که هست بپذیرید."),
                Text("İyi günlerde de karışık duygular yaşayabilirsiniz. Hepsine yer var.", "در روزهای خوب هم ممکن است احساس‌های درهم‌آمیخته داشته باشید. برای همهٔ آن‌ها جا هست."),
                Text("Bugüne gelmek için gösterdiğiniz emek fark edilmeyi hak ediyor.", "تلاشی که برای رسیدن به امروز کرده‌اید شایستهٔ دیده شدن است."),
            ),
            REFRAMING to listOf(
                Text("Küçük mutluluklar da gerçek mutluluklardır.", "شادی‌های کوچک هم شادی‌های واقعی‌اند."),
                Text("Bugün size iyi gelen şeyler, zor günlerde tutunacağınız ipuçları olabilir.", "چیزهایی که امروز حالتان را خوب می‌کنند، شاید در روزهای سخت راهنمای شما باشند."),
                Text("Dinlenmek zaman kaybı değildir; devam edebilmenin bir parçasıdır.", "استراحت وقت تلف کردن نیست، بخشی از توان ادامه دادن است."),
                Text("İlerleme her zaman büyük görünmez. Bazen sakin geçen bir gün de ilerlemedir.", "پیشرفت همیشه بزرگ به نظر نمی‌رسد. گاهی یک روز آرام هم پیشرفت است."),
                Text("Neyin iyi gittiğini fark etmek, sorunları görmezden gelmek demek değildir.", "دیدن آنچه خوب پیش می‌رود به معنای نادیده گرفتن مشکلات نیست."),
            ),
            ACTION to listOf(
                Text("Bugün sizi gülümseten bir şeyi not edin.", "چیزی را که امروز لبخند به لبتان آورد یادداشت کنید."),
                Text("Size iyi gelen birine bugün teşekkür edin.", "امروز از کسی که بودنش حالتان را خوب می‌کند تشکر کنید."),
                Text("Uzun zamandır ertelediğiniz keyifli bir şeye bugün on beş dakika ayırın.", "امروز پانزده دقیقه را به کار دلپذیری بدهید که مدت‌هاست به تعویق انداخته‌اید."),
                Text("Kısa bir yürüyüş yapın ve çevrenizde daha önce fark etmediğiniz bir şeyi bulun.", "کمی پیاده‌روی کنید و در اطرافتان چیزی را پیدا کنید که پیش‌تر متوجهش نشده بودید."),
                Text("Size iyi gelen bir alışkanlığı seçin ve yarın için de küçük bir yer açın.", "یک عادت خوب خود را انتخاب کنید و برای فردا هم جای کوچکی برایش باز کنید."),
            ),
        ),
    )
}
