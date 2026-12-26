import Foundation

/// Why a result holds backup messages. The raw value is the `backup_reason` column of the study sheet.
enum BackupReason: String, Codable {
    case offline
    case network
    case serviceStarting = "service_starting"
    case serviceBusy = "service_busy"
    case quota
    case serverError = "server_error"
}

/// Messages shown when the model cannot be reached. There are no model scores then, so the group comes from
/// the questionnaire totals the app calculates itself, and one message per category is picked at random
/// within that group.
///
/// DRAFT: the texts still need a review by native speakers of both languages. The Android app holds the same
/// texts (BackupMessages.kt) and writes `docs/backup-messages.md`; `BackupMessagesTests` compares this file with it.
enum BackupMessages {

    enum Group: String, CaseIterable {
        /// Any thoughts of self-harm (PHQ-9 item 9): gentle messages only.
        case safety
        case lowMood
        case anxiety
        case lowSelfEsteem
        case doingWell
    }

    struct Text: Equatable {
        let turkish: String
        let persian: String

        subscript(language: AppLanguage) -> String {
            language == .persian ? persian : turkish
        }
    }

    // Common screening cutoffs. They only sort the messages; they are not a diagnosis.
    static let phq9Cutoff = 10
    static let gad7Cutoff = 10
    static let rsesLowBelow = 15

    /// The first rule that applies wins.
    static func group(selfHarmItem: Int, phq9Total: Int, gad7Total: Int, rsesTotal: Int) -> Group {
        if selfHarmItem > 0 { return .safety }
        if phq9Total >= phq9Cutoff { return .lowMood }
        if gad7Total >= gad7Cutoff { return .anxiety }
        if rsesTotal < rsesLowBelow { return .lowSelfEsteem }
        return .doingWell
    }

    /// One random message per category for `group`. Without emotions or message scores: nothing was estimated.
    static func prediction(for group: Group, language: AppLanguage, reason: BackupReason) -> PredictionResponse {
        let messages = (texts[group] ?? []).compactMap { category, options in
            options.randomElement().map {
                PredictionResponse.Message(text: $0[language], category: category, score: nil, author: nil)
            }
        }
        return PredictionResponse(emotions: [:], messages: messages, backupReason: reason)
    }

    // The pipeline's category names, see `MessageCategoryStyle`.
    private static let validation = "Emotional Validation"
    private static let reframing = "Cognitive Reframing"
    private static let action = "Action-Oriented Encouragement"

    /// Five texts for each group and category, 75 in all.
    static let texts: [Group: [(category: String, options: [Text])]] = [
        .safety: [
            (validation, [
                Text(turkish: "Şu an taşıdığınız yük çok ağır olabilir. Bunu tek başınıza taşımak zorunda değilsiniz.", persian: "شاید باری که اکنون بر دوش دارید بسیار سنگین باشد. مجبور نیستید آن را تنها به دوش بکشید."),
                Text(turkish: "Acınız gerçek ve ciddiye alınmayı hak ediyor.", persian: "رنج شما واقعی است و سزاوار آن است که جدی گرفته شود."),
                Text(turkish: "Bu kadar zorlanmanız bir zayıflık ya da suç değil.", persian: "این‌که این‌قدر به شما سخت می‌گذرد، نه ضعف است و نه تقصیر شما."),
                Text(turkish: "Hissettiklerinizi paylaşmak kolay değildir. Bunu burada ifade etmeniz önemli.", persian: "در میان گذاشتن احساسات آسان نیست. این‌که آن را این‌جا بیان کردید مهم است."),
                Text(turkish: "Çok yorulmuş olabilirsiniz. Desteği ve şefkati hak ediyorsunuz.", persian: "شاید بسیار خسته شده باشید. شما سزاوار حمایت و مهربانی هستید."),
            ]),
            (reframing, [
                Text(turkish: "Çok zor anlarda çıkış yolu görünmeyebilir. Bir başkası, sizin şu an göremediğiniz bir desteği görmenize yardım edebilir.", persian: "در لحظه‌های بسیار سخت ممکن است راهی به چشم نیاید. شاید کسی دیگر کمک کند حمایتی را ببینید که اکنون نمی‌بینید."),
                Text(turkish: "Yoğun duygular zamanla değişebilir. Şu an yalnızca bu anı güvende geçirmeniz yeterli.", persian: "احساسات شدید می‌توانند با گذشت زمان تغییر کنند. اکنون همین کافی است که این لحظه را در امنیت بگذرانید."),
                Text(turkish: "Yardım istemek başkalarına yük olmak değildir. İnsanlar birbirine böyle destek olur.", persian: "کمک خواستن به معنای سربار بودن نیست. آدم‌ها همین‌گونه از یکدیگر حمایت می‌کنند."),
                Text(turkish: "Aklınızdan geçen düşünceler ne kadar güçlü olursa olsun, onları tek başınıza çözmeniz gerekmiyor.", persian: "افکاری که از ذهنتان می‌گذرند هر چقدر هم نیرومند باشند، لازم نیست به‌تنهایی از پس آن‌ها برآیید."),
                Text(turkish: "Bugün her şeye bir cevap bulmanız gerekmiyor. Birinin yanınızda olması da bir başlangıçtır.", persian: "لازم نیست امروز برای همه‌چیز پاسخی پیدا کنید. بودن کسی در کنارتان هم یک آغاز است."),
            ]),
            (action, [
                Text(turkish: "Şimdi güvendiğiniz birine yazın ya da onu arayın: “Zor bir andayım, yanımda olur musun?”", persian: "همین حالا به کسی که به او اعتماد دارید پیام بدهید یا زنگ بزنید: «حالم خوب نیست، می‌توانی کنارم باشی؟»"),
                Text(turkish: "Mümkünse şu an yalnız kalmayın. Güvendiğiniz birinin yanına gidin ya da onu yanınıza çağırın.", persian: "اگر ممکن است اکنون تنها نمانید. نزد کسی که به او اعتماد دارید بروید یا از او بخواهید پیش شما بیاید."),
                Text(turkish: "Bugün bir ruh sağlığı uzmanına ya da doktora ulaşın ve aklınızdan geçenleri açıkça anlatın.", persian: "امروز با یک متخصص سلامت روان یا پزشک تماس بگیرید و آنچه را از ذهنتان می‌گذرد آشکارا بگویید."),
                Text(turkish: "Kendinizi güvende hissetmiyorsanız beklemeyin; hemen acil yardım hattını arayın.", persian: "اگر احساس امنیت نمی‌کنید، منتظر نمانید و همین حالا با اورژانس تماس بگیرید."),
                Text(turkish: "Kendinizi daha güvende hissettiğiniz bir yere geçin ve oradan güvendiğiniz birine haber verin.", persian: "به جایی بروید که در آن احساس امنیت بیشتری دارید و از آن‌جا به کسی که به او اعتماد دارید خبر دهید."),
            ]),
        ],
        .lowMood: [
            (validation, [
                Text(turkish: "Bugün her şey ağır geliyorsa bu tembellik değildir. Zor bir dönemden geçiyor olabilirsiniz.", persian: "اگر امروز همه‌چیز سنگین به نظر می‌رسد، این تنبلی نیست. شاید دوران سختی را می‌گذرانید."),
                Text(turkish: "Üzgün olmak için kimseye sebep göstermek zorunda değilsiniz.", persian: "برای غمگین بودن لازم نیست به کسی دلیل بدهید."),
                Text(turkish: "Enerjinizin az olduğu günlerde daha yavaş olmanız anlaşılır bir şey.", persian: "در روزهایی که انرژی کمی دارید، قابل درک است که آهسته‌تر پیش بروید."),
                Text(turkish: "Eskiden keyif veren şeylerin şimdi keyif vermemesi üzücü olabilir. Bu duyguda yalnız değilsiniz.", persian: "این‌که چیزهایی که پیش‌تر لذت‌بخش بودند دیگر لذتی ندارند، می‌تواند غم‌انگیز باشد. در این احساس تنها نیستید."),
                Text(turkish: "Güçlü görünmek zorunda değilsiniz. Yorulduğunuzu söyleyebilirsiniz.", persian: "مجبور نیستید قوی به نظر برسید. می‌توانید بگویید که خسته شده‌اید."),
            ]),
            (reframing, [
                Text(turkish: "Zor bir gün, zor bir hayat demek değildir.", persian: "یک روز سخت به معنای یک زندگی سخت نیست."),
                Text(turkish: "Moralimiz düşükken zihnimiz iyi olanı gözden kaçırabilir. Göremediğiniz şey, yok demek değildir.", persian: "وقتی دلمان گرفته است، ذهن ممکن است چیزهای خوب را نبیند. ندیدنِ چیزی به معنای نبودنِ آن نیست."),
                Text(turkish: "Bugün az şey yapabildiyseniz, bu değerinizin azaldığını göstermez.", persian: "اگر امروز کار کمی از شما برآمد، از ارزش شما چیزی کم نشده است."),
                Text(turkish: "İyileşme düz bir çizgi değildir. Geri adım gibi görünen günler de yolun parçasıdır.", persian: "بهبود یک خط راست نیست. روزهایی که مانند عقب‌گرد به نظر می‌رسند هم بخشی از راه‌اند."),
                Text(turkish: "“Hep böyle kalacak” bir duygunun sesi olabilir; geleceğin kesin bilgisi değildir.", persian: "«همیشه همین‌طور می‌ماند» شاید صدای یک احساس باشد، نه خبری قطعی از آینده."),
            ]),
            (action, [
                Text(turkish: "Bugün için tek bir küçük iş seçin: perdeyi açmak, bir bardak su içmek ya da yüzünüzü yıkamak.", persian: "برای امروز تنها یک کار کوچک انتخاب کنید: کنار زدن پرده، نوشیدن یک لیوان آب یا شستن صورت."),
                Text(turkish: "Beş dakikalığına dışarı çıkın ya da pencerenin önünde durun. İsterseniz sonra devam edersiniz.", persian: "پنج دقیقه بیرون بروید یا کنار پنجره بایستید. اگر خواستید، بعد ادامه می‌دهید."),
                Text(turkish: "Sevdiğiniz birine kısa bir “Nasılsın?” mesajı gönderin.", persian: "به کسی که دوستش دارید یک پیام کوتاه بفرستید: «حالت چطور است؟»"),
                Text(turkish: "Bir işi en küçük parçasına bölün ve yalnızca ilk parçayı yapın.", persian: "یک کار را به کوچک‌ترین بخش‌هایش تقسیم کنید و فقط بخش اول را انجام دهید."),
                Text(turkish: "Bu hisler sürüyorsa bir uzmandan randevu almak bugün atabileceğiniz güçlü bir adımdır.", persian: "اگر این احساس‌ها ادامه دارند، گرفتن وقت از یک متخصص گام ارزشمندی است که می‌توانید امروز بردارید."),
            ]),
        ],
        .anxiety: [
            (validation, [
                Text(turkish: "Sürekli tetikte olmak insanı yorar. Yorgun hissetmeniz çok anlaşılır.", persian: "همیشه گوش‌به‌زنگ بودن آدم را خسته می‌کند. کاملاً قابل درک است که احساس خستگی کنید."),
                Text(turkish: "Kaygılanmanız, sizin için önemli bir şey olduğunu gösterebilir.", persian: "نگرانی شما شاید نشان دهد چیزی برایتان اهمیت دارد."),
                Text(turkish: "Belirsizlik karşısında huzursuz olmak insani bir duygudur.", persian: "بی‌قراری در برابر نامعلوم‌ها احساسی انسانی است."),
                Text(turkish: "Zihniniz susmak bilmiyorsa bu sizin hatanız değil.", persian: "اگر ذهنتان آرام نمی‌گیرد، تقصیر شما نیست."),
                Text(turkish: "Endişeniz başkalarına küçük görünse de size ne kadar ağır geldiği önemlidir.", persian: "حتی اگر نگرانی شما در چشم دیگران کوچک باشد، مهم این است که برای شما چقدر سنگین است."),
            ]),
            (reframing, [
                Text(turkish: "Bir ihtimali düşünmek, onun gerçekleşeceği anlamına gelmez.", persian: "فکر کردن به یک احتمال به این معنا نیست که رخ خواهد داد."),
                Text(turkish: "Her sorunun cevabını bugün bilmeniz gerekmiyor. Yalnızca sıradaki adımı bilmek de yeterli olabilir.", persian: "لازم نیست امروز پاسخ همهٔ پرسش‌ها را بدانید. شاید دانستن گام بعدی کافی باشد."),
                Text(turkish: "Kaygı bir alarm gibidir: Çalması, mutlaka tehlike olduğu anlamına gelmez.", persian: "اضطراب مانند زنگ هشدار است: به صدا درآمدنش همیشه به معنای وجود خطر نیست."),
                Text(turkish: "Daha önce de sizi endişelendiren günler oldu ve bugüne geldiniz.", persian: "پیش از این هم روزهای نگران‌کننده‌ای داشته‌اید و تا امروز پیش آمده‌اید."),
                Text(turkish: "Her şeyi kontrol edemezsiniz; ama küçük bir şeye bugün siz karar verebilirsiniz.", persian: "نمی‌توانید همه‌چیز را در اختیار داشته باشید، اما امروز می‌توانید دربارهٔ یک چیز کوچک تصمیم بگیرید."),
            ]),
            (action, [
                Text(turkish: "Nefesinizi zorlamadan yavaşlatın ve verirken biraz daha uzun tutun. Bunu birkaç kez tekrarlayın.", persian: "بدون فشار آوردن به خود، آهسته‌تر نفس بکشید و بازدم را کمی طولانی‌تر کنید. چند بار تکرار کنید."),
                Text(turkish: "Çevrenizde gördüğünüz beş şeyi sayın. Dikkatinizi yavaşça bulunduğunuz ana getirin.", persian: "پنج چیزی را که در اطرافتان می‌بینید نام ببرید. توجهتان را آرام به همین لحظه بیاورید."),
                Text(turkish: "Endişenizi bir kâğıda yazın. Yanına bugün yapabileceğiniz tek bir şeyi ekleyin.", persian: "نگرانی خود را روی کاغذ بنویسید. کنارش یک کار را که امروز از شما برمی‌آید اضافه کنید."),
                Text(turkish: "Omuzlarınızı gevşetin, ayaklarınızın yere bastığını hissedin ve bir dakika öyle kalın.", persian: "شانه‌هایتان را رها کنید، تماس پاهایتان با زمین را حس کنید و یک دقیقه همان‌طور بمانید."),
                Text(turkish: "Haberlere ve bildirimlere kısa bir ara verin. On dakika bile iyi gelebilir.", persian: "از خبرها و اعلان‌ها کمی فاصله بگیرید. حتی ده دقیقه هم شاید حالتان را بهتر کند."),
            ]),
        ],
        .lowSelfEsteem: [
            (validation, [
                Text(turkish: "Kendinizi yetersiz hissetmek can yakar. Bu duyguyu yaşayan yalnız siz değilsiniz.", persian: "احساس کافی نبودن دردناک است. تنها شما نیستید که این احساس را دارید."),
                Text(turkish: "Kendinize karşı sert olmaya alışmış olabilirsiniz. Bu alışkanlık yorucudur.", persian: "شاید عادت کرده‌اید به خودتان سخت بگیرید. این عادت خسته‌کننده است."),
                Text(turkish: "Başkalarıyla kendinizi kıyaslayıp üzülmeniz anlaşılır. Birçok insan bunu yaşar.", persian: "قابل درک است که از مقایسهٔ خود با دیگران غمگین شوید. بسیاری از آدم‌ها این را تجربه می‌کنند."),
                Text(turkish: "Görülmediğinizi hissettiğinizde kırılmanız çok doğal.", persian: "وقتی احساس می‌کنید دیده نمی‌شوید، رنجیدن کاملاً طبیعی است."),
                Text(turkish: "Kendinizden şüphe ettiğiniz günlerde de saygıyı hak ediyorsunuz.", persian: "حتی در روزهایی که به خودتان شک دارید، سزاوار احترام هستید."),
            ]),
            (reframing, [
                Text(turkish: "Bir hata yaptığınız bir şeydir; olduğunuz kişi değildir.", persian: "اشتباه کاری است که انجام داده‌اید، نه کسی که هستید."),
                Text(turkish: "Değerinizi her gün yeniden kanıtlamanız gerekmiyor.", persian: "لازم نیست هر روز ارزش خود را از نو ثابت کنید."),
                Text(turkish: "Başkalarının en iyi anlarını kendi en zor anlarınızla kıyaslıyor olabilirsiniz.", persian: "شاید بهترین لحظه‌های دیگران را با سخت‌ترین لحظه‌های خودتان مقایسه می‌کنید."),
                Text(turkish: "İçinizdeki eleştirel ses yüksek olabilir; bu, haklı olduğu anlamına gelmez.", persian: "صدای سرزنشگر درون شما شاید بلند باشد، اما این به معنای درست بودنش نیست."),
                Text(turkish: "Mükemmel olmadan da sevilebilir, öğrenebilir ve ilerleyebilirsiniz.", persian: "بدون کامل بودن هم می‌توانید دوست داشته شوید، یاد بگیرید و پیش بروید."),
            ]),
            (action, [
                Text(turkish: "Bir arkadaşınız aynı durumda olsaydı ona ne derdiniz? O cümleyi bugün kendinize söyleyin.", persian: "اگر دوستی در همین وضعیت بود به او چه می‌گفتید؟ امروز همان جمله را به خودتان بگویید."),
                Text(turkish: "Bugün yaptığınız bir şeyi yazın, küçük de olsa. Emeğinizi görünür kılın.", persian: "یک کاری را که امروز انجام داده‌اید بنویسید، حتی اگر کوچک باشد. بگذارید تلاشتان دیده شود."),
                Text(turkish: "Size iltifat edildiğinde bugün yalnızca “Teşekkür ederim” demeyi deneyin.", persian: "اگر امروز کسی از شما تعریف کرد، فقط بگویید «ممنونم»."),
                Text(turkish: "İyi yaptığınız küçük bir işi seçin ve bugün ona on dakika ayırın.", persian: "کار کوچکی را که در آن خوب هستید انتخاب کنید و امروز ده دقیقه به آن بپردازید."),
                Text(turkish: "Yanında kendiniz olabildiğiniz birine bugün biraz zaman ayırın.", persian: "امروز کمی وقت بگذارید برای کسی که کنارش می‌توانید خودتان باشید."),
            ]),
        ],
        .doingWell: [
            (validation, [
                Text(turkish: "Kendinize zaman ayırıp nasıl olduğunuza baktınız. Bu değerli bir alışkanlık.", persian: "برای خودتان وقت گذاشتید و به حال خود نگاه کردید. این عادت ارزشمندی است."),
                Text(turkish: "İyi hissettiğiniz anların tadını çıkarmak hakkınız.", persian: "حق شماست که از لحظه‌های خوبتان لذت ببرید."),
                Text(turkish: "Her gününüz kusursuz geçmek zorunda değil. Bugünü olduğu gibi kabul edebilirsiniz.", persian: "لازم نیست هر روزتان بی‌نقص باشد. می‌توانید امروز را همان‌گونه که هست بپذیرید."),
                Text(turkish: "İyi günlerde de karışık duygular yaşayabilirsiniz. Hepsine yer var.", persian: "در روزهای خوب هم ممکن است احساس‌های درهم‌آمیخته داشته باشید. برای همهٔ آن‌ها جا هست."),
                Text(turkish: "Bugüne gelmek için gösterdiğiniz emek fark edilmeyi hak ediyor.", persian: "تلاشی که برای رسیدن به امروز کرده‌اید شایستهٔ دیده شدن است."),
            ]),
            (reframing, [
                Text(turkish: "Küçük mutluluklar da gerçek mutluluklardır.", persian: "شادی‌های کوچک هم شادی‌های واقعی‌اند."),
                Text(turkish: "Bugün size iyi gelen şeyler, zor günlerde tutunacağınız ipuçları olabilir.", persian: "چیزهایی که امروز حالتان را خوب می‌کنند، شاید در روزهای سخت راهنمای شما باشند."),
                Text(turkish: "Dinlenmek zaman kaybı değildir; devam edebilmenin bir parçasıdır.", persian: "استراحت وقت تلف کردن نیست، بخشی از توان ادامه دادن است."),
                Text(turkish: "İlerleme her zaman büyük görünmez. Bazen sakin geçen bir gün de ilerlemedir.", persian: "پیشرفت همیشه بزرگ به نظر نمی‌رسد. گاهی یک روز آرام هم پیشرفت است."),
                Text(turkish: "Neyin iyi gittiğini fark etmek, sorunları görmezden gelmek demek değildir.", persian: "دیدن آنچه خوب پیش می‌رود به معنای نادیده گرفتن مشکلات نیست."),
            ]),
            (action, [
                Text(turkish: "Bugün sizi gülümseten bir şeyi not edin.", persian: "چیزی را که امروز لبخند به لبتان آورد یادداشت کنید."),
                Text(turkish: "Size iyi gelen birine bugün teşekkür edin.", persian: "امروز از کسی که بودنش حالتان را خوب می‌کند تشکر کنید."),
                Text(turkish: "Uzun zamandır ertelediğiniz keyifli bir şeye bugün on beş dakika ayırın.", persian: "امروز پانزده دقیقه را به کار دلپذیری بدهید که مدت‌هاست به تعویق انداخته‌اید."),
                Text(turkish: "Kısa bir yürüyüş yapın ve çevrenizde daha önce fark etmediğiniz bir şeyi bulun.", persian: "کمی پیاده‌روی کنید و در اطرافتان چیزی را پیدا کنید که پیش‌تر متوجهش نشده بودید."),
                Text(turkish: "Size iyi gelen bir alışkanlığı seçin ve yarın için de küçük bir yer açın.", persian: "یک عادت خوب خود را انتخاب کنید و برای فردا هم جای کوچکی برایش باز کنید."),
            ]),
        ],
    ]
}
