#include <catch2/catch_test_macros.hpp>
#include <catch2/catch_approx.hpp>

#include "nethrlink/workspace.hpp"

#include <cmath>
#include <limits>

using namespace nethrlink;

TEST_CASE("WorkspaceEngine handles DPI scaling and orientation", "[workspace]") {
    ScreenNode phone;
    phone.id = "pixel8";
    phone.name = "Pixel 8";
    phone.is_pc = false;
    phone.width_px = 1080;
    phone.height_px = 2400;
    phone.dpi_scale = 2.0;
    phone.orientation = Orientation::Deg0;

    REQUIRE(phone.logical_width() == Catch::Approx(540.0));
    REQUIRE(phone.logical_height() == Catch::Approx(1200.0));

    phone.orientation = Orientation::Deg90;
    REQUIRE(phone.oriented_width_px() == 2400);
    REQUIRE(phone.oriented_height_px() == 1080);
    REQUIRE(phone.logical_width() == Catch::Approx(1200.0));
    REQUIRE(phone.logical_height() == Catch::Approx(540.0));
}

TEST_CASE("WorkspaceEngine crosses edges across multi-monitor PC and chained Android devices", "[workspace]") {
    WorkspaceEngine ws;

    ScreenNode pc_main{
        .id = "pc-0", .name = "Primary", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .dpi_scale = 1.0
    };
    ScreenNode phone_a{
        .id = "usb-pixel", .name = "Pixel 8", .is_pc = false, .transport = TransportType::UsbAdb,
        .x = 1920.0, .y = 0.0, .width_px = 1080, .height_px = 2160, .dpi_scale = 2.0
    };
    ScreenNode tablet_b{
        .id = "usb-tab", .name = "Galaxy Tab", .is_pc = false, .transport = TransportType::UsbAdb,
        .x = 2460.0, .y = 0.0, .width_px = 2560, .height_px = 1600, .dpi_scale = 2.0
    };

    ws.upsert_screen(pc_main);
    ws.upsert_screen(phone_a);
    ws.upsert_screen(tablet_b);

    // Cross PC right edge into Pixel 8
    auto tr1 = ws.evaluate_crossing("pc-0", 1925.0, 540.0);
    REQUIRE(tr1.has_value());
    REQUIRE(tr1->target_id == "usb-pixel");
    REQUIRE(tr1->crossed_edge == Edge::Right);
    REQUIRE(tr1->target_logical_x == Catch::Approx(5.0));
    REQUIRE(tr1->target_logical_y == Catch::Approx(540.0));

    // Chain across Pixel 8 right edge (width 540) into Galaxy Tab
    auto tr2 = ws.evaluate_crossing("usb-pixel", 544.0, 400.0);
    REQUIRE(tr2.has_value());
    REQUIRE(tr2->target_id == "usb-tab");
    REQUIRE(tr2->target_logical_x == Catch::Approx(4.0));
    REQUIRE(tr2->target_logical_y == Catch::Approx(400.0));

    // Return back from Pixel 8 left edge into PC
    auto tr_back = ws.evaluate_crossing("usb-pixel", -3.0, 300.0);
    REQUIRE(tr_back.has_value());
    REQUIRE(tr_back->target_id == "pc-0");
    REQUIRE(tr_back->crossed_edge == Edge::Left);
    REQUIRE(tr_back->target_logical_x == Catch::Approx(1917.0));
}

TEST_CASE("WorkspaceEngine respects disabled portal edges and edge snapping", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .active_edges = Edge::Left | Edge::Top | Edge::Bottom // Right disabled
    });
    ws.upsert_screen(ScreenNode{
        .id = "android-1", .name = "Phone", .is_pc = false,
        .x = 1935.0, .y = 10.0, .width_px = 1080, .height_px = 2160, .dpi_scale = 2.0
    });

    REQUIRE(ws.snap_to_nearest_edge("android-1", 40.0));
    const auto* snapped = ws.find_screen("android-1");
    REQUIRE(snapped != nullptr);
    REQUIRE(snapped->x == Catch::Approx(1920.0));
    REQUIRE(snapped->y == Catch::Approx(0.0));

    // Right edge of PC is disabled -> no crossing allowed
    auto blocked = ws.evaluate_crossing("pc-0", 1925.0, 200.0);
    REQUIRE_FALSE(blocked.has_value());

    // Roundtrip layout serialization
    std::string serialized = ws.serialize_layout();
    WorkspaceEngine ws2;
    REQUIRE(ws2.deserialize_layout(serialized));
    REQUIRE(ws2.screens().size() == 2);
    REQUIRE(ws2.find_screen("android-1")->x == Catch::Approx(1920.0));
}

TEST_CASE("WorkspaceEngine live edge toggle sync across multi-screen layout", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC-0", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .active_edges = Edge::Left | Edge::Top | Edge::Bottom // Right initially off
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:SM-X115", .name = "samsung SM-X115", .is_pc = false,
        .transport = TransportType::UsbAdb,
        .x = 1920.0, .y = 0.0, .width_px = 1340, .height_px = 800, .dpi_scale = 1.33,
        .active_edges = Edge::All
    });

    REQUIRE_FALSE(ws.evaluate_crossing("pc-0", 1924.0, 400.0).has_value());

    // Toggle Right edge ON live on pc-0
    auto* pc = ws.find_screen("pc-0");
    REQUIRE(pc != nullptr);
    pc->active_edges = pc->active_edges | Edge::Right;

    auto tr = ws.evaluate_crossing("pc-0", 1924.0, 400.0);
    REQUIRE(tr.has_value());
    REQUIRE(tr->target_id == "adb:SM-X115");
    REQUIRE(tr->crossed_edge == Edge::Right);

    // Toggle Left edge OFF live on Android -> crossing from pc-0 Right is blocked
    auto* tab = ws.find_screen("adb:SM-X115");
    REQUIRE(tab != nullptr);
    tab->active_edges = static_cast<Edge>(
        static_cast<uint8_t>(tab->active_edges) & ~static_cast<uint8_t>(Edge::Left)
    );
    REQUIRE_FALSE(ws.evaluate_crossing("pc-0", 1924.0, 400.0).has_value());
    REQUIRE(ws.explain_crossing_block("pc-0", 1924.0, 400.0).find("opp_edge_disabled") != std::string::npos);
}

TEST_CASE("WorkspaceEngine snap_to_nearest_edge ignores disconnected ghost devices", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC-0", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .connected = true
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:old-usb", .name = "Old USB", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5,
        .connected = false
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:active-usb", .name = "Active USB Tab", .is_pc = false,
        .transport = TransportType::UsbAdb,
        .x = 1935.0, .y = 5.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5,
        .connected = true
    });

    REQUIRE(ws.snap_to_nearest_edge("adb:active-usb", 64.0));
    const auto* active = ws.find_screen("adb:active-usb");
    REQUIRE(active != nullptr);
    REQUIRE(active->x == Catch::Approx(1920.0));
    REQUIRE(active->y == Catch::Approx(0.0));

    auto tr = ws.evaluate_crossing("pc-0", 1925.0, 200.0);
    REQUIRE(tr.has_value());
    REQUIRE(tr->target_id == "adb:active-usb");
}

TEST_CASE("WorkspaceEngine maps SM-X115 portrait and landscape coordinates accurately", "[workspace]") {
    WorkspaceEngine ws;
    ScreenNode pc{
        .id = "pc-0", .name = "PC-0", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    };
    ScreenNode tab{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 213.0 / 160.0
    };
    ws.upsert_screen(pc);
    ws.upsert_screen(tab);

    int px = 0, py = 0;
    uint16_t nx = 0, ny = 0;
    WorkspaceEngine::logical_to_device_coords(tab, tab.logical_width(), tab.logical_height(), px, py, nx, ny);
    REQUIRE(px == 799);
    REQUIRE(py == 1339);
    REQUIRE(nx == 65535);
    REQUIRE(ny == 65535);

    // Rotate tablet to landscape (1340x800 reported directly)
    tab.width_px = 1340;
    tab.height_px = 800;
    ws.upsert_screen(tab);
    WorkspaceEngine::logical_to_device_coords(tab, tab.logical_width() * 0.5, tab.logical_height() * 0.5, px, py, nx, ny);
    REQUIRE(px == 670);
    REQUIRE(py == 400);
    REQUIRE(nx == 32768);
    REQUIRE(ny == 32768);
}

TEST_CASE("WorkspaceEngine prevents cursor trapping when returning from taller tablet to shorter PC display", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "Laptop", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1366, .height_px = 768
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1366.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.33125
    });

    // Cursor at y=900 on tablet (below laptop height=768) crossing left still returns to PC cleanly
    auto tr = ws.evaluate_crossing("adb:TEST-TABLET-1", -4.0, 900.0);
    REQUIRE(tr.has_value());
    REQUIRE(tr->target_id == "pc-0");
    REQUIRE(tr->crossed_edge == Edge::Left);
    REQUIRE(tr->target_logical_y < 768.0);
}

TEST_CASE("WorkspaceEngine handles Top and Bottom monitor edge transitions", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "Main", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .active_edges = Edge::Bottom
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:bottom-tab", .name = "SM-X115", .is_pc = false,
        .x = 290.0, .y = 1080.0, .width_px = 1340, .height_px = 800,
        .active_edges = Edge::Top
    });

    auto to_tab = ws.evaluate_crossing("pc-0", 960.0, 1085.0);
    REQUIRE(to_tab.has_value());
    REQUIRE(to_tab->target_id == "adb:bottom-tab");
    REQUIRE(to_tab->crossed_edge == Edge::Bottom);
    REQUIRE(to_tab->target_logical_x == Catch::Approx(670.0).margin(1.0));

    auto back_pc = ws.evaluate_crossing("adb:bottom-tab", 670.0, -5.0);
    REQUIRE(back_pc.has_value());
    REQUIRE(back_pc->target_id == "pc-0");
    REQUIRE(back_pc->crossed_edge == Edge::Top);
}

TEST_CASE("WorkspaceEngine handles mixed orientation multi-device chains", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Left | Edge::Right, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:left", .is_pc = false, .x = -600.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 800.0 / 600.0, .active_edges = Edge::Right, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:right", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 1340, .height_px = 800, .active_edges = Edge::Left, .connected = true});

    auto go_left = ws.evaluate_crossing("pc-0", -2.0, 400.0);
    REQUIRE(go_left.has_value());
    REQUIRE(go_left->target_id == "adb:left");

    auto go_right = ws.evaluate_crossing("pc-0", 1922.0, 400.0);
    REQUIRE(go_right.has_value());
    REQUIRE(go_right->target_id == "adb:right");
}

TEST_CASE("WorkspaceEngine handles disabled edges without unintended crossing", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::None, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:right", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true});
    REQUIRE_FALSE(ws.evaluate_crossing("pc-0", 1925.0, 500.0).has_value());
    REQUIRE_FALSE(ws.explain_crossing_block("pc-0", 1925.0, 500.0).empty());
}

TEST_CASE("WorkspaceEngine snap_to_nearest_edge snaps adjacent tablet cleanly", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:tab", .is_pc = false, .x = 1938.0, .y = 10.0, .width_px = 800, .height_px = 1340, .connected = true});
    ws.snap_to_nearest_edge("adb:tab", 100.0);
    const ScreenNode* snapped = ws.find_screen("adb:tab");
    REQUIRE(snapped != nullptr);
    REQUIRE(snapped->x == Catch::Approx(1920.0));
}

TEST_CASE("WorkspaceEngine handles zero or invalid scale gracefully in coordinate mapping", "[workspace]") {
    ScreenNode node{.id = "adb:zero", .width_px = 800, .height_px = 1340, .dpi_scale = 0.0};
    int px = -1, py = -1;
    uint16_t nx = 1, ny = 1;
    WorkspaceEngine::logical_to_device_coords(node, 400.0, 670.0, px, py, nx, ny);
    REQUIRE(px >= 0);
    REQUIRE(px < 800);
    REQUIRE(py >= 0);
    REQUIRE(py < 1340);
}

TEST_CASE("WorkspaceEngine find_screen returns null for unknown ID and non-null for active host", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .connected = true});
    REQUIRE(ws.find_screen("pc-0") != nullptr);
    REQUIRE(ws.find_screen("missing-id") == nullptr);
}

TEST_CASE("WorkspaceEngine handles device removal without leaving stale active screen links", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:tmp", .is_pc = false, .x = 1920.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true});
    REQUIRE(ws.evaluate_crossing("pc-0", 1925.0, 200.0).has_value());
    ws.remove_screen("adb:tmp");
    REQUIRE(ws.find_screen("adb:tmp") == nullptr);
    REQUIRE_FALSE(ws.evaluate_crossing("pc-0", 1925.0, 200.0).has_value());
}

TEST_CASE("WorkspaceEngine handles vertical clamping when crossing horizontally between mismatched heights", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:tall", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1600, .active_edges = Edge::Left, .connected = true});

    auto cross = ws.evaluate_crossing("pc-0", 1922.0, 1070.0);
    REQUIRE(cross.has_value());
    REQUIRE(cross->target_logical_y >= 0.0);
    REQUIRE(cross->target_logical_y < 1600.0);
}

TEST_CASE("WorkspaceEngine handles 270-degree display rotation bounds accurately", "[workspace]") {
    ScreenNode tab{.id = "adb:rot270", .is_pc = false, .width_px = 800, .height_px = 1340, .dpi_scale = 1.0, .orientation = Orientation::Deg270};
    REQUIRE(tab.oriented_width_px() == 1340);
    REQUIRE(tab.oriented_height_px() == 800);
    int px = 0, py = 0;
    uint16_t nx = 0, ny = 0;
    WorkspaceEngine::logical_to_device_coords(tab, 670.0, 400.0, px, py, nx, ny);
    REQUIRE(px == 670);
    REQUIRE(py == 400);
}

TEST_CASE("WorkspaceEngine maps 90-degree orientation and clamps boundary inputs", "[workspace]") {
    ScreenNode tab{.id = "adb:rot90", .is_pc = false, .width_px = 800, .height_px = 1340, .dpi_scale = 2.0, .orientation = Orientation::Deg90};
    REQUIRE(tab.oriented_width_px() == 1340);
    REQUIRE(tab.oriented_height_px() == 800);
    REQUIRE(tab.logical_width() == Catch::Approx(670.0));
    REQUIRE(tab.logical_height() == Catch::Approx(400.0));
    int px = 0, py = 0;
    uint16_t nx = 0, ny = 0;
    WorkspaceEngine::logical_to_device_coords(tab, -50.0, 9999.0, px, py, nx, ny);
    REQUIRE(px == 0);
    REQUIRE(py == 799);
}

TEST_CASE("WorkspaceEngine explain_crossing_block reports clear reason for unmatched edges", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true});
    const std::string reason = ws.explain_crossing_block("pc-0", 1925.0, 500.0);
    REQUIRE_FALSE(reason.empty());
}

TEST_CASE("WorkspaceEngine ScreenNode right and bottom reflect DPI-scaled logical bounds", "[workspace]") {
    ScreenNode tab{.id = "adb:dpi", .is_pc = false, .x = 1920.0, .y = 100.0, .width_px = 800, .height_px = 1340, .dpi_scale = 2.0};
    REQUIRE(tab.right() == Catch::Approx(1920.0 + 400.0));
    REQUIRE(tab.bottom() == Catch::Approx(100.0 + 670.0));
}

TEST_CASE("WorkspaceEngine handles 180-degree display rotation dimensions accurately", "[workspace]") {
    ScreenNode tab{.id = "adb:rot180", .is_pc = false, .width_px = 800, .height_px = 1340, .dpi_scale = 1.0, .orientation = Orientation::Deg180};
    REQUIRE(tab.oriented_width_px() == 800);
    REQUIRE(tab.oriented_height_px() == 1340);
}

TEST_CASE("WorkspaceEngine normalized coordinates span 0 to 65535 at extremes", "[workspace]") {
    ScreenNode tab{.id = "adb:norm", .is_pc = false, .width_px = 800, .height_px = 1340, .dpi_scale = 1.0};
    int px = 0, py = 0;
    uint16_t nx = 0, ny = 0;
    WorkspaceEngine::logical_to_device_coords(tab, 0.0, 0.0, px, py, nx, ny);
    REQUIRE(nx == 0);
    REQUIRE(ny == 0);
    WorkspaceEngine::logical_to_device_coords(tab, 800.0, 1340.0, px, py, nx, ny);
    REQUIRE(nx == 65535);
    REQUIRE(ny == 65535);
}

TEST_CASE("WorkspaceEngine upsert_screen updates existing screen geometry in place", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "adb:tab", .is_pc = false, .x = 1920.0, .width_px = 800, .height_px = 1340, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:tab", .is_pc = false, .x = 2560.0, .width_px = 800, .height_px = 1340, .connected = true});
    const ScreenNode* found = ws.find_screen("adb:tab");
    REQUIRE(found != nullptr);
    REQUIRE(found->x == Catch::Approx(2560.0));
}

TEST_CASE("WorkspaceEngine ignores disconnected target screens during crossing evaluation", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:off", .is_pc = false, .x = 1920.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = false});
    REQUIRE_FALSE(ws.evaluate_crossing("pc-0", 1925.0, 500.0).has_value());
}

TEST_CASE("WorkspaceEngine respects disabled active_edges mask on source screen", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::None, .connected = true});
    ws.upsert_screen(ScreenNode{.id = "adb:tab", .is_pc = false, .x = 1920.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true});
    REQUIRE_FALSE(ws.evaluate_crossing("pc-0", 1925.0, 500.0).has_value());
}

TEST_CASE("WorkspaceEngine clamps negative dpi_scale safely via logical_width", "[workspace]") {
    ScreenNode tab{.id = "adb:dpi", .is_pc = false, .width_px = 800, .height_px = 1340, .dpi_scale = 0.0};
    REQUIRE(tab.logical_width() > 0.0);
    REQUIRE(tab.logical_height() > 0.0);
}

TEST_CASE("WorkspaceEngine handles non-finite coords and rejects malformed layout strings", "[workspace]") {
    ScreenNode tab{.id = "adb:nan", .is_pc = false, .width_px = 800, .height_px = 1340, .dpi_scale = 1.0};
    int px = -1, py = -1;
    uint16_t nx = 1, ny = 1;
    WorkspaceEngine::logical_to_device_coords(
        tab,
        std::numeric_limits<double>::quiet_NaN(),
        std::numeric_limits<double>::infinity(),
        px, py, nx, ny
    );
    REQUIRE(px == 0);
    REQUIRE(nx == 0);
    REQUIRE(py == 1339);
    REQUIRE(ny == 65535);

    WorkspaceEngine ws;
    ws.set_screens({ScreenNode{.id = "pc-0", .is_pc = true, .width_px = 1920, .height_px = 1080}});
    REQUIRE_FALSE(ws.deserialize_layout("pc-0|PC|notanint|0|0|0|1920|1080|1|0|15\n"));
    REQUIRE_FALSE(ws.deserialize_layout("pc-0|PC|1|0|nan|0|1920|1080|1|0|15\n"));
    REQUIRE_FALSE(ws.deserialize_layout("pc-0|PC|1|0|0|0|0|1080|1|0|15\n"));
    REQUIRE_FALSE(ws.deserialize_layout("|PC|1|0|0|0|1920|1080|1|0|15\n"));
    REQUIRE_FALSE(ws.deserialize_layout("pc-0|PC|1|0|0|0|1920|1080|1|45|15\n"));
    REQUIRE(ws.screens().size() == 1);
    REQUIRE(ws.screens()[0].id == "pc-0");
}

TEST_CASE("WorkspaceEngine align_device_to_host places and maps cursor across all 4 sides", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "Laptop", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .dpi_scale = 1.0,
        .active_edges = Edge::None, .connected = true
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:tab", .name = "SM-X115", .is_pc = false,
        .x = 5000.0, .y = 5000.0, .width_px = 1340, .height_px = 800, .dpi_scale = 1.33125,
        .active_edges = Edge::None, .connected = true
    });
    REQUIRE_FALSE(ws.infer_alignment_side("adb:tab").has_value());

    REQUIRE(ws.align_device_to_host("adb:tab", PlacementSide::Left));
    REQUIRE(ws.infer_alignment_side("adb:tab") == PlacementSide::Left);
    auto tr_left = ws.evaluate_crossing("pc-0", -4.0, 540.0);
    REQUIRE(tr_left.has_value());
    REQUIRE(tr_left->target_id == "adb:tab");

    REQUIRE(ws.align_device_to_host("adb:tab", PlacementSide::Right));
    REQUIRE(ws.infer_alignment_side("adb:tab") == PlacementSide::Right);
    auto tr_right = ws.evaluate_crossing("pc-0", 1924.0, 540.0);
    REQUIRE(tr_right.has_value());
    REQUIRE(tr_right->target_id == "adb:tab");

    REQUIRE(ws.align_device_to_host("adb:tab", PlacementSide::Top));
    REQUIRE(ws.infer_alignment_side("adb:tab") == PlacementSide::Top);
    auto tr_top = ws.evaluate_crossing("pc-0", 960.0, -4.0);
    REQUIRE(tr_top.has_value());
    REQUIRE(tr_top->target_id == "adb:tab");

    REQUIRE(ws.align_device_to_host("adb:tab", PlacementSide::Bottom));
    REQUIRE(ws.infer_alignment_side("adb:tab") == PlacementSide::Bottom);
    auto tr_bot = ws.evaluate_crossing("pc-0", 960.0, 1084.0);
    REQUIRE(tr_bot.has_value());
    REQUIRE(tr_bot->target_id == "adb:tab");
}

TEST_CASE("WorkspaceEngine align_device_to_host chains multiple devices on same side without overlapping", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "Laptop", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .dpi_scale = 1.0,
        .active_edges = Edge::None, .connected = true
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:tab", .name = "SM-X115", .is_pc = false,
        .x = 0.0, .y = 0.0, .width_px = 1340, .height_px = 800, .dpi_scale = 1.33125,
        .active_edges = Edge::None, .connected = true
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:phone", .name = "M2006C3LII", .is_pc = false,
        .x = 0.0, .y = 0.0, .width_px = 720, .height_px = 1600, .dpi_scale = 2.0,
        .active_edges = Edge::None, .connected = true
    });

    REQUIRE(ws.align_device_to_host("adb:tab", PlacementSide::Right));
    REQUIRE(ws.align_device_to_host("adb:phone", PlacementSide::Right));

    const auto* tab = ws.find_screen("adb:tab");
    const auto* phone = ws.find_screen("adb:phone");
    REQUIRE(tab != nullptr);
    REQUIRE(phone != nullptr);
    REQUIRE(tab->x == Catch::Approx(1920.0));
    REQUIRE(phone->x == Catch::Approx(tab->right()));

    auto pc_to_tab = ws.evaluate_crossing("pc-0", 1924.0, 540.0);
    REQUIRE(pc_to_tab.has_value());
    REQUIRE(pc_to_tab->target_id == "adb:tab");

    auto tab_to_phone = ws.evaluate_crossing("adb:tab", tab->logical_width() + 4.0, tab->logical_height() * 0.5);
    REQUIRE(tab_to_phone.has_value());
    REQUIRE(tab_to_phone->target_id == "adb:phone");
}

TEST_CASE("WorkspaceEngine normalize_orientation handles all angles and invalid values", "[workspace]") {
    REQUIRE(normalize_orientation(0) == Orientation::Deg0);
    REQUIRE(normalize_orientation(90) == Orientation::Deg90);
    REQUIRE(normalize_orientation(180) == Orientation::Deg180);
    REQUIRE(normalize_orientation(270) == Orientation::Deg270);
    REQUIRE(normalize_orientation(360) == Orientation::Deg0);
    REQUIRE(normalize_orientation(450) == Orientation::Deg90);
    REQUIRE(normalize_orientation(45) == Orientation::Deg0);
}

TEST_CASE("WorkspaceEngine handles upside-down 180 to landscape 90/270 transitions independently per device", "[workspace]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .active_edges = Edge::All, .connected = true
    });
    // Samsung SM-X115 in landscape (90 deg), natural 800x1340
    ws.upsert_screen(ScreenNode{
        .id = "adb:sm-x115", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 213.0 / 160.0,
        .orientation = Orientation::Deg90, .active_edges = Edge::All, .connected = true
    });
    // Xiaomi M2006C3LII connects in upside-down portrait (180 deg), natural 720x1600
    ws.upsert_screen(ScreenNode{
        .id = "adb:m2006", .name = "M2006C3LII", .is_pc = false,
        .x = -360.0, .y = 0.0, .width_px = 720, .height_px = 1600, .dpi_scale = 2.0,
        .orientation = Orientation::Deg180, .active_edges = Edge::All, .connected = true
    });

    const auto* tab = ws.find_screen("adb:sm-x115");
    auto* phone = ws.find_screen("adb:m2006");
    REQUIRE(tab->oriented_width_px() == 1340);
    REQUIRE(tab->oriented_height_px() == 800);
    REQUIRE(phone->oriented_width_px() == 720);
    REQUIRE(phone->oriented_height_px() == 1600);

    // Rotate Xiaomi from 180° upside-down portrait -> 90° landscape, then -> 270° reverse landscape
    for (Orientation rot : {Orientation::Deg90, Orientation::Deg270}) {
        phone->orientation = rot;
        REQUIRE(phone->oriented_width_px() == 1600);
        REQUIRE(phone->oriented_height_px() == 720);

        int px0 = 0, py0 = 0, px1 = 0, py1 = 0;
        uint16_t nx0 = 0, ny0 = 0, nx1 = 0, ny1 = 0;
        WorkspaceEngine::logical_to_device_coords(*phone, 100.0, 50.0, px0, py0, nx0, ny0);
        WorkspaceEngine::logical_to_device_coords(*phone, 500.0, 250.0, px1, py1, nx1, ny1);
        REQUIRE(px1 > px0);
        REQUIRE(py1 > py0);
        REQUIRE(nx1 > nx0);
        REQUIRE(ny1 > ny0);
    }

    // SM-X115 must remain completely unaffected
    REQUIRE(ws.find_screen("adb:sm-x115")->orientation == Orientation::Deg90);
    REQUIRE(ws.find_screen("adb:sm-x115")->oriented_width_px() == 1340);
    REQUIRE(ws.find_screen("adb:sm-x115")->oriented_height_px() == 800);
}
