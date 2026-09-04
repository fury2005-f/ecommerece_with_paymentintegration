package com.ultimate.ecommerce.dev;

import com.ultimate.ecommerce.catalog.CacheService;
import com.ultimate.ecommerce.domain.Category;
import com.ultimate.ecommerce.domain.Inventory;
import com.ultimate.ecommerce.domain.Product;
import com.ultimate.ecommerce.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class SeedService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final OrderEventLogRepository orderEventLogRepository;
    private final OutboxRepository outboxRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final OrderSagaRepository orderSagaRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderRepository orderRepository;
    private final InventoryReservationRepository reservationRepository;
    private final CacheService cache;

    public record SeedResult(List<String> categories, int products, List<String> lowStockSkus) {}

    @Transactional
    public SeedResult seed() {
        // wipe (respect FK order)
        orderEventLogRepository.deleteAllInBatch();
        outboxRepository.deleteAllInBatch();
        processedEventRepository.deleteAllInBatch();
        idempotencyKeyRepository.deleteAllInBatch();
        orderSagaRepository.deleteAllInBatch();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        reservationRepository.deleteAllInBatch();
        inventoryRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();

        Map<String, Long> cat = new LinkedHashMap<>();
        for (String[] c : new String[][]{
                {"electronics", "Electronics", "Gadgets, audio and computing"},
                {"home", "Home & Kitchen", "Everything for a comfortable home"},
                {"apparel", "Apparel", "Clothing and accessories"},
                {"outdoors", "Outdoors", "Gear for the trail and the campsite"},
                {"books", "Books", "Fiction, non-fiction and reference"}}) {
            Category e = new Category();
            e.setSlug(c[0]);
            e.setName(c[1]);
            e.setDescription(c[2]);
            cat.put(c[0], categoryRepository.save(e).getId());
        }

        // sku, name, category, price paise, available, 3d model (nullable), description
        Object[][] rows = {
                {"ELEC-HDPH-01", "Aurora Wireless Headphones", "electronics", 799900, 25, "headphones.glb",
                        "Closed-back cans with a machined aluminium yoke and memory-foam pads that seal without clamping. 40 mm drivers, 30-hour battery, and a wired port for when it runs out."},
                {"ELEC-SPKR-02", "PulseBox Bluetooth Speaker", "electronics", 349900, 40, "speaker.glb",
                        "A sealed two-way cabinet small enough for a shelf and stiff enough not to buzz at volume. Pairs in seconds and remembers the last device it saw."},
                {"ELEC-WTCH-03", "Chrono Smartwatch S2", "electronics", 1299900, 1, "watch.glb",
                        "A 42 mm watch with a sapphire face, a real rotating crown, and a week of battery between charges. Shows your notifications without nagging you about them."},
                {"ELEC-EBUD-04", "DriftBuds Pro ANC Earbuds", "electronics", 549900, 18, null,
                        "Vented tips that cut engine drone without the pressure headache, in a case that recharges them four times over. Tap controls you can feel through gloves."},
                {"ELEC-KEYB-05", "Clack75 Mechanical Keyboard", "electronics", 899900, 12, null,
                        "A 75% board with a gasket-mounted plate, hot-swap switches, and double-shot keycaps that won't shine. Wired or wireless on the same layout."},
                {"ELEC-MOUS-06", "Glide Ergo Wireless Mouse", "electronics", 299900, 30, null,
                        "Shaped for a relaxed hand rather than a claw, with a silent scroll wheel and a sensor that tracks on glass. One AA battery lasts about a year."},
                {"ELEC-PWRB-07", "Voltcore 20000mAh Power Bank", "electronics", 249900, 50, null,
                        "Enough charge for four phone days or one laptop top-up, over USB-C at 65 watts. An LED ring shows what's left, to the tenth."},
                {"HOME-MUG-01", "Kiln Ceramic Mug (Set of 2)", "home", 129900, 60, "mug.glb",
                        "Stoneware fired twice for a dense, chip-resistant body, with a handle sized for a whole hand. Holds 350 ml and stays warm longer than it looks like it should."},
                {"HOME-KETL-02", "SteepRight Electric Kettle", "home", 279900, 22, null,
                        "A one-litre gooseneck kettle with a dial thermometer in the lid, so pour-over water lands where you set it. Boil-dry cutoff and a lid you can open one-handed."},
                {"HOME-LAMP-03", "Halo Desk Lamp", "home", 199900, 1, "lamp.glb",
                        "A counter-weighted arm that stays exactly where you leave it, over a diffused LED head with no visible dots. Warm-to-cool dimming on a single knob."},
                {"HOME-KNFE-04", "EdgeCraft 8\" Chef Knife", "home", 389900, 15, null,
                        "A full-tang blade of high-carbon stainless, hollow-ground and balanced at the bolster. It arrives sharp; a few passes on a steel keep it there."},
                {"HOME-BOTL-05", "Terra Insulated Bottle 1L", "home", 149900, 45, null,
                        "Double-walled steel that holds ice for a full day and coffee hot for most of one. Wide mouth for cleaning, narrow enough to drink from without a splash."},
                {"HOME-BLNK-06", "Cloudweave Throw Blanket", "home", 219900, 20, null,
                        "A tight herringbone weave in recycled cotton, heavy enough to drape and keep its shape over the arm of a chair. Washes without pilling."},
                {"APRL-TSHIRT-01", "Everyday Pima Tee", "apparel", 89900, 80, null,
                        "Long-staple Peruvian cotton knitted at a mid weight that survives the wash without going shapeless. A set-in collar that lies flat from day one."},
                {"APRL-HOOD-02", "TrailMark Fleece Hoodie", "apparel", 249900, 35, null,
                        "Grid fleece that traps warmth without the bulk, with a hood cut to sit under a shell and zip pockets rather than open ones."},
                {"APRL-CAP-03", "SixPanel Canvas Cap", "apparel", 69900, 1, null,
                        "Washed cotton canvas with a mid-height crown and a pre-curved brim you won't have to break in. A brass slide adjuster, no plastic snap."},
                {"APRL-SOCK-04", "CushionStep Merino Socks (3-pack)", "apparel", 79900, 55, null,
                        "Merino blended with nylon for wear resistance — cushioned underfoot, thin over the instep so boots still close, and no tight band at the top."},
                {"APRL-JKT-05", "StormLite Packable Rain Jacket", "apparel", 549900, 14, null,
                        "A three-layer shell that keeps rain out and lets sweat leave, folding into its own chest pocket at the size of a sandwich. Taped seams, pit zips, an adjustable hood."},
                {"OUTD-TENT-01", "Ridgeline 2P Backpacking Tent", "outdoors", 1899900, 8, "tent.glb",
                        "A freestanding two-pole tent that pitches in a couple of minutes and takes weather from any side. Two doors, two vestibules, a floor that stays dry over a groundsheet."},
                {"OUTD-PACK-02", "SummitPack 45L Backpack", "outdoors", 749900, 16, null,
                        "A frame-sheet pack sized for two or three nights, with a hip belt that carries the load off your shoulders. Roll-top closure and side compression, no zippers to fail."},
                {"OUTD-STOVE-03", "EmberJet Camp Stove", "outdoors", 329900, 24, null,
                        "A remote-canister burner that simmers as well as it boils, on a wide base that holds a real pot steady. Around three minutes to a litre."},
                {"OUTD-LNTN-04", "Lumen Rechargeable Lantern", "outdoors", 179900, 2, null,
                        "A collapsible lantern that runs 40 hours on low and doubles as a power bank in a pinch. A frosted globe for even light and a metal bail for hanging it."},
                {"BOOK-NOVL-01", "The Cartographer's Dilemma", "books", 49900, 100, null,
                        "A novel about a mapmaker asked to leave one island off the charts, and what that choice costs over thirty years. Sewn binding, legible type, a ribbon marker."},
                {"BOOK-TECH-02", "Designing Event-Driven Systems", "books", 89900, 40, null,
                        "A working reference on message logs, idempotency, and the failure modes you only meet in production. The kind of book you keep within reach of the keyboard."},
        };

        List<String> low = new ArrayList<>();
        for (Object[] r : rows) {
            String sku = (String) r[0];
            Product p = new Product();
            p.setSku(sku);
            p.setName((String) r[1]);
            p.setDescription((String) r[6]);
            p.setCategoryId(cat.get((String) r[2]));
            p.setPricePaise(((Number) r[3]).longValue());
            p.setImageUrl(null); // the storefront draws a line-art glyph per SKU
            p.setThreeDModelUrl((String) r[5]);
            p.setActive(true);
            productRepository.save(p);

            int available = ((Number) r[4]).intValue();
            Inventory inv = new Inventory();
            inv.setSku(sku);
            inv.setAvailable(available);
            inv.setReserved(0);
            inventoryRepository.save(inv);
            cache.setStock(sku, available);
            if (available <= 1) low.add(sku);
        }

        cache.evictAllLists();
        return new SeedResult(new ArrayList<>(cat.keySet()), rows.length, low);
    }
}
