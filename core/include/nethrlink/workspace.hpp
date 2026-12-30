#pragma once

#include "nethrlink/types.hpp"

#include <optional>
#include <string>
#include <vector>

namespace nethrlink {

enum class PlacementSide : uint8_t {
    Left = 0,
    Right = 1,
    Top = 2,
    Bottom = 3,
};

struct EdgeTransition {
    std::string target_id;
    Edge crossed_edge = Edge::None;
    // Target cursor coordinates in target screen's logical coordinates
    double target_logical_x = 0.0;
    double target_logical_y = 0.0;
    // Target pixel coordinates in target screen's oriented physical pixels
    int target_px_x = 0;
    int target_px_y = 0;
    // Normalized [0..65535] coordinates
    uint16_t norm_x = 0;
    uint16_t norm_y = 0;
};

class WorkspaceEngine {
public:
    void upsert_screen(const ScreenNode& node);
    bool remove_screen(const std::string& id);
    void set_screens(std::vector<ScreenNode> nodes);

    const std::vector<ScreenNode>& screens() const noexcept { return screens_; }
    ScreenNode* find_screen(const std::string& id);
    const ScreenNode* find_screen(const std::string& id) const;

    // Snap `screen_id` cleanly onto the nearest edge of any other screen within `snap_threshold`.
    bool snap_to_nearest_edge(const std::string& screen_id, double snap_threshold = 36.0);

    // Position `screen_id` cleanly on `side` of `host_id` (or primary host PC when empty),
    // enabling the shared boundary edges so cursor crossing works immediately.
    bool align_device_to_host(
        const std::string& screen_id,
        PlacementSide side,
        const std::string& host_id = ""
    );

    // Infer which side of the primary host monitor `screen_id` is adjacent to, if aligned.
    std::optional<PlacementSide> infer_alignment_side(
        const std::string& screen_id,
        const std::string& host_id = ""
    ) const;

    // Find which screen contains global workspace coordinate (gx, gy).
    const ScreenNode* screen_at_global(double gx, double gy) const;

    // Given current screen `current_id` and proposed local coordinates `(local_x, local_y)`,
    // determine if the cursor stepped past an active edge into an adjacent screen.
    // Returns std::nullopt if still inside `current_id` or blocked by no adjacent screen.
    std::optional<EdgeTransition> evaluate_crossing(
        const std::string& current_id,
        double local_x,
        double local_y
    ) const;

    // Diagnostic helper explaining why evaluate_crossing returned std::nullopt.
    std::string explain_crossing_block(
        const std::string& current_id,
        double local_x,
        double local_y
    ) const;

    // Convert local logical coordinates on `screen_id` to pixel and normalized [0..65535] coordinates.
    static void logical_to_device_coords(
        const ScreenNode& screen,
        double local_x,
        double local_y,
        int& out_px_x,
        int& out_px_y,
        uint16_t& out_norm_x,
        uint16_t& out_norm_y
    );

    // Serialize/deserialize screen positions for persistence.
    std::string serialize_layout() const;
    bool deserialize_layout(const std::string& text);

private:
    std::vector<ScreenNode> screens_;
};

} // namespace nethrlink
