package com.example.domain

import com.example.model.NetUnit

/**
 * Offline curated catalog of common Indonesian minimarket Non-Food retail products
 * (shampoo, body wash, toothpaste, detergent, dish soap, tissue, diapers, personal care).
 * Enables 0-Cloud-LLM on-device OCR recognition on non-food aisles alongside Food & Beverage.
 */
object NonFoodIndonesianCatalog {

    data class NonFoodProfile(
        val brand: String,
        val canonicalName: String,
        val requiredTokens: List<String>,
        val anyOfTokens: List<String> = emptyList(),
        val defaultNetValue: Double,
        val defaultUnit: NetUnit,
        val forbiddenTokens: List<String> = emptyList(),
        val barcode: String? = null
    )

    @Volatile
    private var bundledEntries: List<NonFoodProfile> = emptyList()

    fun registerBundledProfiles(profiles: List<NonFoodProfile>) {
        bundledEntries = profiles
    }

    fun totalProfileCount(): Int = entries.size + bundledEntries.size

    fun findByBarcode(barcode: String): NonFoodProfile? {
        val clean = barcode.filter { it.isDigit() }
        if (clean.length < 8) return null
        return bundledEntries.firstOrNull { it.barcode == clean }
            ?: entries.firstOrNull { it.barcode == clean }
    }

    val entries: List<NonFoodProfile> = listOf(
        // Hair Care
        NonFoodProfile("Pantene", "Pantene Shampoo", listOf("pantene"), emptyList(), 160.0, NetUnit.ML),
        NonFoodProfile("Sunsilk", "Sunsilk Shampoo", listOf("sunsilk"), emptyList(), 160.0, NetUnit.ML),
        NonFoodProfile("Clear", "Clear Anti Dandruff Shampoo", listOf("clear"), listOf("shampoo", "sampo", "menthol", "cool", "ice", "dandruff"), 160.0, NetUnit.ML),
        NonFoodProfile("Head & Shoulders", "Head & Shoulders Shampoo", listOf("head", "shoulders"), emptyList(), 160.0, NetUnit.ML),
        NonFoodProfile("Zinc", "Zinc Anti Dandruff Shampoo", listOf("zinc"), listOf("shampoo", "sampo", "cool", "refreshing", "clean", "active", "black"), 170.0, NetUnit.ML),
        NonFoodProfile("Rejoice", "Rejoice Shampoo", listOf("rejoice"), emptyList(), 150.0, NetUnit.ML),
        NonFoodProfile("Tresemme", "Tresemme Shampoo", listOf("tresemme"), emptyList(), 170.0, NetUnit.ML),
        NonFoodProfile("Serasoft", "Serasoft Serum Shampoo", listOf("serasoft"), emptyList(), 170.0, NetUnit.ML),
        NonFoodProfile("Lifebuoy", "Lifebuoy Shampoo", listOf("lifebuoy"), listOf("shampoo", "sampo", "strong", "shiny", "dandruff", "hairfall"), 170.0, NetUnit.ML),
        NonFoodProfile("Dove", "Dove Shampoo", listOf("dove"), listOf("shampoo", "sampo", "hair", "nutritive", "damage", "serum"), 135.0, NetUnit.ML),
        // Body Wash & Soap
        NonFoodProfile("Lifebuoy", "Lifebuoy Sabun Mandi", listOf("lifebuoy"), listOf("sabun", "bodywash", "body", "total", "mild", "lemon", "cool", "refill"), 400.0, NetUnit.ML),
        NonFoodProfile("Dettol", "Dettol Sabun Cair", listOf("dettol"), emptyList(), 410.0, NetUnit.ML),
        NonFoodProfile("Biore", "Biore Body Foam", listOf("biore"), emptyList(), 400.0, NetUnit.ML),
        NonFoodProfile("Nuvo", "Nuvo Family Sabun", listOf("nuvo"), emptyList(), 400.0, NetUnit.ML),
        NonFoodProfile("Shinzui", "Shinzui Body Cleanser", listOf("shinzui"), emptyList(), 400.0, NetUnit.ML),
        NonFoodProfile("Lux", "Lux Botanicals Sabun", listOf("lux"), listOf("botanicals", "sabun", "soft", "rose", "magical", "velvet", "body"), 400.0, NetUnit.ML),
        NonFoodProfile("Giv", "Giv Body Wash", listOf("giv"), listOf("body", "sabun", "white", "hijab", "perfumed", "glowing"), 400.0, NetUnit.ML),
        NonFoodProfile("Dove", "Dove Body Wash", listOf("dove"), listOf("body", "wash", "deeply", "nourishing", "go", "fresh"), 400.0, NetUnit.ML),
        // Oral Care
        NonFoodProfile("Pepsodent", "Pepsodent Pasta Gigi", listOf("pepsodent"), emptyList(), 190.0, NetUnit.G),
        NonFoodProfile("Sensodyne", "Sensodyne Pasta Gigi", listOf("sensodyne"), emptyList(), 100.0, NetUnit.G),
        NonFoodProfile("Close Up", "Close Up Pasta Gigi", listOf("closeup"), emptyList(), 160.0, NetUnit.G),
        NonFoodProfile("Close Up", "Close Up Pasta Gigi", listOf("close", "up"), listOf("menthol", "fresh", "pasta", "gel", "everfresh"), 160.0, NetUnit.G),
        NonFoodProfile("Ciptadent", "Ciptadent Pasta Gigi", listOf("ciptadent"), emptyList(), 190.0, NetUnit.G),
        NonFoodProfile("Formula", "Formula Pasta Gigi", listOf("formula"), listOf("pasta", "gigi", "strong", "protector", "charcoal", "sikat"), 160.0, NetUnit.G),
        // Laundry & Softener
        NonFoodProfile("Rinso", "Rinso Deterjen", listOf("rinso"), emptyList(), 700.0, NetUnit.G),
        NonFoodProfile("Attack", "Attack Jaz1 / Deterjen", listOf("attack"), emptyList(), 750.0, NetUnit.G),
        NonFoodProfile("Jaz1", "Jaz1 Deterjen", listOf("jaz1"), emptyList(), 800.0, NetUnit.G),
        NonFoodProfile("Daia", "Daia Deterjen", listOf("daia"), emptyList(), 800.0, NetUnit.G),
        NonFoodProfile("So Klin", "So Klin Deterjen / Lantai", listOf("soklin"), emptyList(), 780.0, NetUnit.ML),
        NonFoodProfile("So Klin", "So Klin Deterjen / Lantai", listOf("klin"), listOf("liquid", "softergent", "lantai", "pewangi", "rapika", "smart"), 780.0, NetUnit.ML),
        NonFoodProfile("Molto", "Molto Pelembut Pakaian", listOf("molto"), emptyList(), 650.0, NetUnit.ML),
        NonFoodProfile("Downy", "Downy Pewangi Pakaian", listOf("downy"), emptyList(), 650.0, NetUnit.ML),
        NonFoodProfile("Kispray", "Kispray Pelicin Pakaian", listOf("kispray"), emptyList(), 300.0, NetUnit.ML),
        NonFoodProfile("Rapika", "Rapika Pelicin Pakaian", listOf("rapika"), emptyList(), 300.0, NetUnit.ML),
        // Dish & Home Cleaning
        NonFoodProfile("Sunlight", "Sunlight Cuci Piring", listOf("sunlight"), emptyList(), 650.0, NetUnit.ML),
        NonFoodProfile("Mama Lemon", "Mama Lemon Cuci Piring", listOf("mama", "lemon"), emptyList(), 680.0, NetUnit.ML),
        NonFoodProfile("Mama Lime", "Mama Lime Cuci Piring", listOf("mama", "lime"), emptyList(), 680.0, NetUnit.ML),
        NonFoodProfile("Wipol", "Wipol Karbol Pembersih Lantai", listOf("wipol"), emptyList(), 750.0, NetUnit.ML),
        NonFoodProfile("Super Pell", "Super Pell Pembersih Lantai", listOf("super", "pell"), emptyList(), 770.0, NetUnit.ML),
        NonFoodProfile("Vixal", "Vixal Pembersih Porselen", listOf("vixal"), emptyList(), 500.0, NetUnit.ML),
        NonFoodProfile("Harpic", "Harpic Pembersih Toilet", listOf("harpic"), emptyList(), 450.0, NetUnit.ML),
        NonFoodProfile("Baygon", "Baygon Obat Nyamuk", listOf("baygon"), emptyList(), 600.0, NetUnit.ML),
        NonFoodProfile("Autan", "Autan Lotion Anti Nyamuk", listOf("autan"), emptyList(), 50.0, NetUnit.ML),
        NonFoodProfile("Soffell", "Soffell Anti Nyamuk", listOf("soffell"), emptyList(), 60.0, NetUnit.G),
        NonFoodProfile("Stella", "Stella Pengharum Ruangan", listOf("stella"), listOf("air", "freshener", "matic", "all", "one", "daily", "fresh", "parfum"), 200.0, NetUnit.ML),
        // Tissue, Diapers, Sanitary
        NonFoodProfile("Paseo", "Paseo Facial Tissue", listOf("paseo"), emptyList(), 250.0, NetUnit.PCS),
        NonFoodProfile("Nice", "Nice Facial Tissue", listOf("nice"), listOf("tissue", "tisu", "facial", "ply", "soft", "sheets"), 180.0, NetUnit.PCS),
        NonFoodProfile("Jolly", "Jolly Facial Tissue", listOf("jolly"), emptyList(), 250.0, NetUnit.PCS),
        NonFoodProfile("Tessa", "Tessa Facial Tissue", listOf("tessa"), emptyList(), 200.0, NetUnit.PCS),
        NonFoodProfile("Mitu", "Mitu Baby Tisu Basah", listOf("mitu"), emptyList(), 50.0, NetUnit.PCS),
        NonFoodProfile("MamyPoko", "MamyPoko Pants Popok", listOf("mamypoko"), emptyList(), 30.0, NetUnit.PCS),
        NonFoodProfile("Sweety", "Sweety Silver / Bronze Pants", listOf("sweety"), emptyList(), 30.0, NetUnit.PCS),
        NonFoodProfile("Merries", "Merries Good Skin Popok", listOf("merries"), emptyList(), 26.0, NetUnit.PCS),
        NonFoodProfile("Pampers", "Pampers Popok Bayi", listOf("pampers"), emptyList(), 30.0, NetUnit.PCS),
        NonFoodProfile("Laurier", "Laurier Pembalut", listOf("laurier"), emptyList(), 16.0, NetUnit.PCS),
        NonFoodProfile("Charm", "Charm Pembalut", listOf("charm"), listOf("body", "fit", "extra", "maxi", "cooling", "fresh", "safe", "night"), 16.0, NetUnit.PCS),
        // Skincare & Personal Care
        NonFoodProfile("Rexona", "Rexona Deodorant", listOf("rexona"), emptyList(), 45.0, NetUnit.ML),
        NonFoodProfile("Nivea", "Nivea Personal Care", listOf("nivea"), emptyList(), 100.0, NetUnit.ML),
        NonFoodProfile("Garnier", "Garnier Skincare", listOf("garnier"), emptyList(), 100.0, NetUnit.ML),
        NonFoodProfile("Wardah", "Wardah Skincare", listOf("wardah"), emptyList(), 100.0, NetUnit.ML),
        NonFoodProfile("Kahf", "Kahf Face Wash / Grooming", listOf("kahf"), emptyList(), 100.0, NetUnit.ML),
        NonFoodProfile("Pond's", "Pond's Facial Foam", listOf("ponds"), emptyList(), 100.0, NetUnit.G),
        NonFoodProfile("Vaseline", "Vaseline Body Lotion", listOf("vaseline"), emptyList(), 200.0, NetUnit.ML),
        NonFoodProfile("Citra", "Citra Hand & Body Lotion", listOf("citra"), listOf("lotion", "bengkoang", "pearly", "glow", "hand", "body", "facial"), 230.0, NetUnit.ML),
        NonFoodProfile("Emina", "Emina Skincare", listOf("emina"), emptyList(), 50.0, NetUnit.ML),
        NonFoodProfile("Gatsby", "Gatsby Styling / Perfume", listOf("gatsby"), emptyList(), 100.0, NetUnit.ML),
        NonFoodProfile("Zwitsal", "Zwitsal Baby Care", listOf("zwitsal"), emptyList(), 200.0, NetUnit.ML),
        NonFoodProfile("Cussons", "Cussons Baby Care", listOf("cussons"), emptyList(), 200.0, NetUnit.ML),
        NonFoodProfile("My Baby", "My Baby Minyak Telon / Powder", listOf("baby"), listOf("telon", "plus", "powder", "bedak", "hair", "body", "eucalyptus"), 90.0, NetUnit.ML),
        NonFoodProfile("Johnson's", "Johnson's Baby Care", listOf("johnsons"), emptyList(), 200.0, NetUnit.ML),
        NonFoodProfile("Pigeon", "Pigeon Baby Care", listOf("pigeon"), emptyList(), 200.0, NetUnit.ML),
        NonFoodProfile("Emeron", "Emeron Shampoo / Hair Care", listOf("emeron"), emptyList(), 170.0, NetUnit.ML),
        NonFoodProfile("Ellips", "Ellips Hair Vitamin", listOf("ellips"), emptyList(), 6.0, NetUnit.PCS),
        NonFoodProfile("Axe", "Axe Deodorant Body Spray", listOf("axe"), listOf("deodorant", "bodyspray", "dark", "ice", "black", "apollo", "gold"), 135.0, NetUnit.ML),
        NonFoodProfile("Posh", "Posh Perfumed Body Spray", listOf("posh"), listOf("perfumed", "spray", "men", "hijab", "wishes", "blaze", "cool"), 150.0, NetUnit.ML),
        NonFoodProfile("Marina", "Marina Hand & Body Lotion", listOf("marina"), listOf("uv", "white", "healthy", "glow", "lotion", "natural", "hydro"), 185.0, NetUnit.ML),
        NonFoodProfile("Scarlett", "Scarlett Body / Skincare", listOf("scarlett"), emptyList(), 300.0, NetUnit.ML),
        NonFoodProfile("Skintific", "Skintific Skincare", listOf("skintific"), emptyList(), 30.0, NetUnit.G),
        NonFoodProfile("Glad2Glow", "Glad2Glow Skincare", listOf("glad2glow"), emptyList(), 30.0, NetUnit.G),
        NonFoodProfile("Antis", "Antis Hand Sanitizer", listOf("antis"), listOf("sanitizer", "jeruk", "nipis", "gel", "spray", "kuman"), 55.0, NetUnit.ML),
        NonFoodProfile("Listerine", "Listerine Obat Kumur", listOf("listerine"), emptyList(), 250.0, NetUnit.ML),
        NonFoodProfile("Oral-B", "Oral-B Sikat Gigi", listOf("oralb"), emptyList(), 1.0, NetUnit.PCS),
        // Additional Laundry, Cleaning & Household
        NonFoodProfile("Gentle Gen", "Gentle Gen Deterjen Cair", listOf("gentle", "gen"), emptyList(), 700.0, NetUnit.ML),
        NonFoodProfile("Sayang", "Sayang Deterjen", listOf("sayang"), listOf("deterjen", "liquid", "rose", "lavender", "original", "bubuk"), 800.0, NetUnit.G),
        NonFoodProfile("Boom", "Boom Deterjen", listOf("boom"), listOf("deterjen", "cinta", "bunga", "rose", "lavender", "jeruk"), 800.0, NetUnit.G),
        NonFoodProfile("Royale", "Royale Pelembut Pakaian", listOf("royale"), listOf("soklin", "softener", "pelembut", "hot", "summer", "purple", "sunny", "hijab"), 650.0, NetUnit.ML),
        NonFoodProfile("SOS", "SOS Pembersih Lantai", listOf("sos"), listOf("lantai", "pembersih", "antibacterial", "sereh", "apple", "orange", "floral"), 750.0, NetUnit.ML),
        NonFoodProfile("Porstex", "Porstex Pembersih Porselen", listOf("porstex"), emptyList(), 500.0, NetUnit.ML),
        NonFoodProfile("Mr Muscle", "Mr Muscle Pembersih", listOf("muscle"), listOf("axi", "clear", "glass", "kaca", "dapur", "kitchen", "lantai"), 500.0, NetUnit.ML),
        NonFoodProfile("Cling", "Cling Pembersih Kaca", listOf("cling"), listOf("kaca", "glass", "cleaner", "ocean", "fresh", "lemon"), 425.0, NetUnit.ML),
        NonFoodProfile("Hit", "Hit Obat Nyamuk", listOf("hit"), listOf("aerosol", "expert", "lily", "orange", "nyamuk", "mat", "liquid"), 600.0, NetUnit.ML),
        NonFoodProfile("Glade", "Glade Pengharum Ruangan", listOf("glade"), emptyList(), 180.0, NetUnit.G),
        NonFoodProfile("Dahlia", "Dahlia Pengharum / Kamper", listOf("dahlia"), listOf("kamper", "pengharum", "fresh", "heritage", "toilet", "ball"), 150.0, NetUnit.G),
        // Additional Tissue, Diapers, Sanitary, Pet Food & Batteries
        NonFoodProfile("Montiss", "Montiss Facial Tissue", listOf("montiss"), emptyList(), 150.0, NetUnit.PCS),
        NonFoodProfile("Livi", "Livi Tissue", listOf("livi"), listOf("tissue", "tisu", "eco", "evo", "facial", "napkin"), 150.0, NetUnit.PCS),
        NonFoodProfile("Softex", "Softex Pembalut", listOf("softex"), emptyList(), 16.0, NetUnit.PCS),
        NonFoodProfile("Hers Protex", "Hers Protex Pembalut", listOf("protex"), emptyList(), 16.0, NetUnit.PCS),
        NonFoodProfile("Makuku", "Makuku SAP Diapers", listOf("makuku"), emptyList(), 28.0, NetUnit.PCS),
        NonFoodProfile("Baby Happy", "Baby Happy Body Fit Pants", listOf("baby", "happy"), emptyList(), 30.0, NetUnit.PCS),
        NonFoodProfile("Whiskas", "Whiskas Makanan Kucing", listOf("whiskas"), emptyList(), 80.0, NetUnit.G),
        NonFoodProfile("Me-O", "Me-O Makanan Kucing", listOf("meo"), listOf("cat", "kucing", "tuna", "ocean", "mackerel", "creamy", "pouch"), 80.0, NetUnit.G),
        NonFoodProfile("Energizer", "Energizer Baterai Alkaline", listOf("energizer"), emptyList(), 2.0, NetUnit.PCS),
        NonFoodProfile("ABC Alkaline", "ABC Baterai Alkaline", listOf("abc"), listOf("alkaline", "baterai", "battery", "millenium", "super", "power"), 2.0, NetUnit.PCS),
        NonFoodProfile("Panasonic", "Panasonic Baterai", listOf("panasonic"), listOf("baterai", "battery", "alkaline", "evolta", "prima"), 2.0, NetUnit.PCS),
        // International Personal Care & Household Staples
        NonFoodProfile("Colgate", "Colgate Toothpaste", listOf("colgate"), emptyList(), 150.0, NetUnit.G),
        NonFoodProfile("Oral-B", "Oral-B Dental Care", listOf("oral", "b"), emptyList(), 1.0, NetUnit.PCS),
        NonFoodProfile("Listerine", "Listerine Mouthwash", listOf("listerine"), emptyList(), 500.0, NetUnit.ML),
        NonFoodProfile("Tide", "Tide Laundry Detergent", listOf("tide"), listOf("liquid", "pods", "detergent", "clean", "original"), 1000.0, NetUnit.ML),
        NonFoodProfile("Ariel", "Ariel Laundry Detergent", listOf("ariel"), listOf("liquid", "detergent", "pods", "matic", "clean"), 1000.0, NetUnit.ML),
        NonFoodProfile("Kleenex", "Kleenex Facial Tissue", listOf("kleenex"), emptyList(), 160.0, NetUnit.SHEET),
        NonFoodProfile("Bounty", "Bounty Paper Towels", listOf("bounty"), listOf("paper", "towel", "towels", "roll", "rolls"), 2.0, NetUnit.ROLL),
        NonFoodProfile("Charmin", "Charmin Bath Tissue", listOf("charmin"), emptyList(), 4.0, NetUnit.ROLL),
        NonFoodProfile("Pampers", "Pampers Diapers", listOf("pampers"), emptyList(), 32.0, NetUnit.PCS),
        NonFoodProfile("Huggies", "Huggies Diapers", listOf("huggies"), emptyList(), 32.0, NetUnit.PCS),
        NonFoodProfile("Neutrogena", "Neutrogena Skincare", listOf("neutrogena"), emptyList(), 150.0, NetUnit.ML),
        NonFoodProfile("Cetaphil", "Cetaphil Gentle Cleanser", listOf("cetaphil"), emptyList(), 250.0, NetUnit.ML)
    )

    fun findMatch(ocrText: String): NonFoodProfile? {
        val rawTokens = ocrText.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
        if (rawTokens.isEmpty()) return null

        val tokens = LinkedHashSet<String>(rawTokens.size * 2)
        for (tok in rawTokens) {
            tokens.add(tok)
            if (tok.any { it in 'a'..'z' }) {
                tokens.add(tok.replace('0', 'o').replace('1', 'l').replace('5', 's'))
            }
        }

        fun matches(entry: NonFoodProfile): Boolean {
            if (entry.forbiddenTokens.any { bad -> IndonesianProductCatalog.tokenMatchesFuzzy(bad, tokens) }) {
                return false
            }
            val reqOk = entry.requiredTokens.all { req ->
                IndonesianProductCatalog.tokenMatchesFuzzy(req, tokens)
            }
            if (!reqOk) return false
            return entry.anyOfTokens.isEmpty() || entry.anyOfTokens.any { opt ->
                IndonesianProductCatalog.tokenMatchesFuzzy(opt, tokens)
            }
        }

        // Check bundled Open Beauty / Open Products Facts entries with more specific token sets first when 3+ tokens match,
        // otherwise fall back to high-precision curated brand entries.
        val specificBundled = bundledEntries
            .filter { it.requiredTokens.size >= 3 && matches(it) }
            .maxByOrNull { it.requiredTokens.size }
        if (specificBundled != null) return specificBundled

        return entries.firstOrNull { matches(it) }
            ?: bundledEntries.firstOrNull { matches(it) }
    }
}
