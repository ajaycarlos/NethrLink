#pragma once

#include <algorithm>
#include <cmath>

namespace nethrlink::desktop::ui {

struct CanvasViewport {
    static constexpr float kDefaultZoom = 0.20f;
    static constexpr float kMinZoom = 0.08f;
    static constexpr float kMaxZoom = 0.55f;
    static constexpr float kDefaultPanX = 110.0f;
    static constexpr float kDefaultPanY = 110.0f;

    float zoom = kDefaultZoom;
    float pan_x = kDefaultPanX;
    float pan_y = kDefaultPanY;

    void reset() noexcept {
        zoom = kDefaultZoom;
        pan_x = kDefaultPanX;
        pan_y = kDefaultPanY;
    }

    void pan_by(float dx, float dy) noexcept {
        if (std::isfinite(dx)) pan_x += dx;
        if (std::isfinite(dy)) pan_y += dy;
    }

    void world_to_local(double wx, double wy, float& out_lx, float& out_ly) const noexcept {
        out_lx = pan_x + static_cast<float>(wx) * zoom;
        out_ly = pan_y + static_cast<float>(wy) * zoom;
    }

    void local_to_world(float lx, float ly, double& out_wx, double& out_wy) const noexcept {
        float safe_zoom = zoom > 1e-4f ? zoom : kDefaultZoom;
        out_wx = static_cast<double>((lx - pan_x) / safe_zoom);
        out_wy = static_cast<double>((ly - pan_y) / safe_zoom);
    }

    void zoom_around_local(float local_x, float local_y, float delta_zoom) noexcept {
        if (!std::isfinite(delta_zoom) || !std::isfinite(local_x) || !std::isfinite(local_y)) {
            return;
        }
        float old_zoom = zoom;
        float new_zoom = std::clamp(old_zoom + delta_zoom, kMinZoom, kMaxZoom);
        if (std::abs(new_zoom - old_zoom) < 1e-6f) {
            return;
        }
        float ratio = new_zoom / old_zoom;
        pan_x = local_x - (local_x - pan_x) * ratio;
        pan_y = local_y - (local_y - pan_y) * ratio;
        zoom = new_zoom;
    }

    static bool hit_test_rect(
        float px,
        float py,
        float r0x,
        float r0y,
        float r1x,
        float r1y
    ) noexcept {
        return px >= r0x && px <= r1x && py >= r0y && py <= r1y;
    }
};

} // namespace nethrlink::desktop::ui
