#include <catch2/catch_test_macros.hpp>
#include <catch2/catch_approx.hpp>

#include "ui/canvas_viewport.hpp"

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
