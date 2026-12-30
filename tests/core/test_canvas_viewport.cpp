#include <catch2/catch_test_macros.hpp>
#include <catch2/catch_approx.hpp>

#include "app_state.hpp"
#include "ui/canvas_viewport.hpp"

using nethrlink::PlacementSide;
using nethrlink::desktop::parse_placement_side;
using nethrlink::desktop::placement_side_label;
using nethrlink::desktop::placement_side_to_string;
using nethrlink::desktop::ui::CanvasViewport;

TEST_CASE("CanvasViewport translates world coordinates by pan and zoom", "[canvas]") {
    CanvasViewport vp;
    vp.pan_by(-85.0f, 42.5f);

    float lx = 0.0f, ly = 0.0f;
    vp.world_to_local(1000.0, 500.0, lx, ly);
    REQUIRE(lx == Catch::Approx(110.0f - 85.0f + 1000.0f * 0.20f));
    REQUIRE(ly == Catch::Approx(110.0f + 42.5f + 500.0f * 0.20f));

    double wx = 0.0, wy = 0.0;
    vp.local_to_world(lx, ly, wx, wy);
    REQUIRE(wx == Catch::Approx(1000.0).margin(1e-3));
    REQUIRE(wy == Catch::Approx(500.0).margin(1e-3));

    REQUIRE(CanvasViewport::hit_test_rect(lx, ly, lx - 10.0f, ly - 10.0f, lx + 20.0f, ly + 20.0f));
    REQUIRE_FALSE(CanvasViewport::hit_test_rect(lx - 15.0f, ly, lx - 10.0f, ly - 10.0f, lx + 20.0f, ly + 20.0f));
}

TEST_CASE("CanvasViewport zoom_around_local keeps cursor world point stationary and resets cleanly", "[canvas]") {
    CanvasViewport vp;
    vp.pan_by(140.0f, -60.0f);

    const float cursor_x = 420.0f;
    const float cursor_y = 260.0f;
    double wx_before = 0.0, wy_before = 0.0;
    vp.local_to_world(cursor_x, cursor_y, wx_before, wy_before);

    vp.zoom_around_local(cursor_x, cursor_y, 0.12f);
    float lx_after = 0.0f, ly_after = 0.0f;
    vp.world_to_local(wx_before, wy_before, lx_after, ly_after);

    REQUIRE(lx_after == Catch::Approx(cursor_x).margin(1e-2));
    REQUIRE(ly_after == Catch::Approx(cursor_y).margin(1e-2));

    vp.reset();
    REQUIRE(vp.zoom == Catch::Approx(CanvasViewport::kDefaultZoom));
    REQUIRE(vp.pan_x == Catch::Approx(CanvasViewport::kDefaultPanX));
    REQUIRE(vp.pan_y == Catch::Approx(CanvasViewport::kDefaultPanY));
}

TEST_CASE("PlacementSide strings parse and serialize cleanly with Right default", "[ui]") {
    REQUIRE(parse_placement_side("") == PlacementSide::Right);
    REQUIRE(parse_placement_side("unknown") == PlacementSide::Right);
    REQUIRE(parse_placement_side("left") == PlacementSide::Left);
    REQUIRE(parse_placement_side("Left") == PlacementSide::Left);
    REQUIRE(parse_placement_side("right") == PlacementSide::Right);
    REQUIRE(parse_placement_side("top") == PlacementSide::Top);
    REQUIRE(parse_placement_side("Bottom") == PlacementSide::Bottom);

    REQUIRE(std::string(placement_side_to_string(PlacementSide::Left)) == "left");
    REQUIRE(std::string(placement_side_to_string(PlacementSide::Right)) == "right");
    REQUIRE(std::string(placement_side_to_string(PlacementSide::Top)) == "top");
    REQUIRE(std::string(placement_side_to_string(PlacementSide::Bottom)) == "bottom");

    REQUIRE(std::string(placement_side_label(PlacementSide::Left)) == "Left");
    REQUIRE(std::string(placement_side_label(PlacementSide::Right)) == "Right");
    REQUIRE(std::string(placement_side_label(PlacementSide::Top)) == "Top");
    REQUIRE(std::string(placement_side_label(PlacementSide::Bottom)) == "Bottom");
}

TEST_CASE("CanvasViewport frame_bounds centers negative Left/Top layouts cleanly", "[canvas]") {
    CanvasViewport vp;
    vp.frame_bounds(-800.0, 0.0, 1920.0, 1080.0, 800.0f, 400.0f, 48.0f);
    float left_x = 0.0f, left_y = 0.0f;
    float right_x = 0.0f, right_y = 0.0f;
    vp.world_to_local(-800.0, 0.0, left_x, left_y);
    vp.world_to_local(1920.0, 1080.0, right_x, right_y);
    REQUIRE(left_x >= 47.5f);
    REQUIRE(right_x <= 752.5f);
    REQUIRE(left_y >= 47.5f);
    REQUIRE(right_y <= 352.5f);
}

TEST_CASE("AppConfig defaults hide DevMode and use unified dark portal layout defaults", "[ui]") {
    nethrlink::desktop::AppConfig cfg;
    REQUIRE_FALSE(cfg.dev_mode);
    REQUIRE_FALSE(cfg.verbose_diagnostics);
    REQUIRE_FALSE(cfg.suppress_drag_device_hint);
    REQUIRE_FALSE(cfg.show_drag_device_callout);
    REQUIRE_FALSE(cfg.device_position_chosen);
    REQUIRE(cfg.preferred_placement == PlacementSide::Right);
    REQUIRE(cfg.active_page == nethrlink::desktop::DesktopPage::Bridge);
}
