#include "nethrlink/workspace.hpp"

#include <algorithm>
#include <cmath>
#include <limits>
#include <sstream>

namespace nethrlink {

namespace {

constexpr double kEdgeTolerance = 8.0;

double overlap_1d(double a0, double a1, double b0, double b1) noexcept {
    return std::min(a1, b1) - std::max(a0, b0);
}

double clamp_d(double v, double lo, double hi) noexcept {
    if (hi <= lo) return lo;
    if (!std::isfinite(v)) {
        return std::isnan(v) ? lo : (v < 0.0 ? lo : hi);
    }
    return std::max(lo, std::min(hi, v));
}

bool parse_int_exact(const std::string& s, int& out) noexcept {
    if (s.empty()) return false;
    try {
        size_t pos = 0;
        const int v = std::stoi(s, &pos, 10);
        if (pos != s.size()) return false;
        out = v;
        return true;
    } catch (...) {
        return false;
    }
}

bool parse_double_exact(const std::string& s, double& out) noexcept {
    if (s.empty()) return false;
    try {
        size_t pos = 0;
        const double v = std::stod(s, &pos);
        if (pos != s.size() || !std::isfinite(v)) return false;
        out = v;
        return true;
    } catch (...) {
        return false;
    }
}

} // namespace

void WorkspaceEngine::upsert_screen(const ScreenNode& node) {
    for (auto& s : screens_) {
        if (s.id == node.id) {
            s = node;
            return;
        }
    }
    screens_.push_back(node);
}

bool WorkspaceEngine::remove_screen(const std::string& id) {
    auto it = std::remove_if(screens_.begin(), screens_.end(), [&](const ScreenNode& s) {
        return s.id == id;
    });
    if (it == screens_.end()) return false;
    screens_.erase(it, screens_.end());
    return true;
}

void WorkspaceEngine::set_screens(std::vector<ScreenNode> nodes) {
    screens_ = std::move(nodes);
}

ScreenNode* WorkspaceEngine::find_screen(const std::string& id) {
    for (auto& s : screens_) {
        if (s.id == id) return &s;
    }
    return nullptr;
}

const ScreenNode* WorkspaceEngine::find_screen(const std::string& id) const {
    for (const auto& s : screens_) {
        if (s.id == id) return &s;
    }
    return nullptr;
}

bool WorkspaceEngine::snap_to_nearest_edge(const std::string& screen_id, double snap_threshold) {
    ScreenNode* target = find_screen(screen_id);
    if (!target) return false;

    double best_dist = snap_threshold;
    double best_x = target->x;
    double best_y = target->y;
    bool snapped = false;

    const double tw = target->logical_width();
    const double th = target->logical_height();

    for (const auto& other : screens_) {
        if (other.id == screen_id) continue;
        if (!other.is_pc && !other.connected) continue;

        // Horizontal adjacency (Left/Right edge snapping) when Y spans overlap
        if (overlap_1d(target->y, target->y + th, other.y, other.bottom()) > -snap_threshold) {
            double d_right_of_other = std::abs(target->x - other.right());
            if (d_right_of_other < best_dist) {
                best_dist = d_right_of_other;
                best_x = other.right();
                best_y = target->y;
                if (std::abs(target->y - other.y) < 20.0) best_y = other.y;
                snapped = true;
            }
            double d_left_of_other = std::abs((target->x + tw) - other.x);
            if (d_left_of_other < best_dist) {
                best_dist = d_left_of_other;
                best_x = other.x - tw;
                best_y = target->y;
                if (std::abs(target->y - other.y) < 20.0) best_y = other.y;
                snapped = true;
            }
        }

        // Vertical adjacency (Top/Bottom edge snapping) when X spans overlap
        if (overlap_1d(target->x, target->x + tw, other.x, other.right()) > -snap_threshold) {
            double d_below_other = std::abs(target->y - other.bottom());
            if (d_below_other < best_dist) {
                best_dist = d_below_other;
                best_y = other.bottom();
                best_x = target->x;
                if (std::abs(target->x - other.x) < 20.0) best_x = other.x;
                snapped = true;
            }
            double d_above_other = std::abs((target->y + th) - other.y);
            if (d_above_other < best_dist) {
                best_dist = d_above_other;
                best_y = other.y - th;
                best_x = target->x;
                if (std::abs(target->x - other.x) < 20.0) best_x = other.x;
                snapped = true;
            }
        }
    }

    if (snapped) {
        target->x = best_x;
        target->y = best_y;
    }
    return snapped;
}

bool WorkspaceEngine::align_device_to_host(
    const std::string& screen_id,
    PlacementSide side,
    const std::string& host_id
) {
    ScreenNode* target = find_screen(screen_id);
    if (!target || target->is_pc) return false;

    ScreenNode* host = nullptr;
    if (!host_id.empty()) {
        host = find_screen(host_id);
    } else {
        for (auto& s : screens_) {
            if (s.is_pc) {
                host = &s;
                break;
            }
        }
    }
    if (!host || host->id == target->id) return false;

    const double hw = host->logical_width();
    const double hh = host->logical_height();
    const double tw = target->logical_width();
    const double th = target->logical_height();

    // If another connected device already sits on the requested side of `host`, chain cleanly
    // outward along that axis so multi-device auto-align never overlaps tiles.
    ScreenNode* anchor = host;
    for (;;) {
        const double aw = anchor->logical_width();
        const double ah = anchor->logical_height();
        double cand_x = 0.0;
        double cand_y = 0.0;
        switch (side) {
            case PlacementSide::Left:
                cand_x = anchor->x - tw;
                cand_y = anchor->y + (ah - th) * 0.5;
                break;
            case PlacementSide::Right:
                cand_x = anchor->right();
                cand_y = anchor->y + (ah - th) * 0.5;
                break;
            case PlacementSide::Top:
                cand_x = anchor->x + (aw - tw) * 0.5;
                cand_y = anchor->y - th;
                break;
            case PlacementSide::Bottom:
                cand_x = anchor->x + (aw - tw) * 0.5;
                cand_y = anchor->bottom();
                break;
        }
        ScreenNode* blocker = nullptr;
        for (auto& other : screens_) {
            if (other.id == target->id || other.id == anchor->id || other.is_pc || !other.connected) continue;
            const double ox = overlap_1d(cand_x, cand_x + tw, other.x, other.right());
            const double oy = overlap_1d(cand_y, cand_y + th, other.y, other.bottom());
            if (ox > 8.0 && oy > 8.0) {
                blocker = &other;
                break;
            }
        }
        if (blocker) {
            anchor = blocker;
            continue;
        }
        target->x = cand_x;
        target->y = cand_y;
        break;
    }

    Edge anchor_edge = Edge::Right;
    switch (side) {
        case PlacementSide::Left:   anchor_edge = Edge::Left; break;
        case PlacementSide::Right:  anchor_edge = Edge::Right; break;
        case PlacementSide::Top:    anchor_edge = Edge::Top; break;
        case PlacementSide::Bottom: anchor_edge = Edge::Bottom; break;
    }

    anchor->active_edges = anchor->active_edges | anchor_edge;
    target->active_edges = target->active_edges | opposite_edge(anchor_edge);
    (void)hw;
    (void)hh;
    return true;
}

std::optional<PlacementSide> WorkspaceEngine::infer_alignment_side(
    const std::string& screen_id,
    const std::string& host_id
) const {
    const ScreenNode* target = find_screen(screen_id);
    if (!target || target->is_pc) return std::nullopt;

    const ScreenNode* host = nullptr;
    if (!host_id.empty()) {
        host = find_screen(host_id);
    } else {
        for (const auto& s : screens_) {
            if (s.is_pc) {
                host = &s;
                break;
            }
        }
    }
    if (!host || host->id == target->id) return std::nullopt;

    constexpr double kAlignTol = 16.0;
    const bool y_overlap = overlap_1d(target->y, target->bottom(), host->y, host->bottom()) > -kAlignTol;
    const bool x_overlap = overlap_1d(target->x, target->right(), host->x, host->right()) > -kAlignTol;

    double best_gap = kAlignTol + 0.001;
    std::optional<PlacementSide> best_side;

    if (y_overlap) {
        const double gap_left = std::abs(target->right() - host->x);
        if (gap_left < best_gap) {
            best_gap = gap_left;
            best_side = PlacementSide::Left;
        }
        const double gap_right = std::abs(target->x - host->right());
        if (gap_right < best_gap) {
            best_gap = gap_right;
            best_side = PlacementSide::Right;
        }
    }
    if (x_overlap) {
        const double gap_top = std::abs(target->bottom() - host->y);
        if (gap_top < best_gap) {
            best_gap = gap_top;
            best_side = PlacementSide::Top;
        }
        const double gap_bottom = std::abs(target->y - host->bottom());
        if (gap_bottom < best_gap) {
            best_gap = gap_bottom;
            best_side = PlacementSide::Bottom;
        }
    }

    return best_side;
}

const ScreenNode* WorkspaceEngine::screen_at_global(double gx, double gy) const {
    for (const auto& s : screens_) {
        if (!s.connected) continue;
        if (gx >= s.x && gx < s.right() && gy >= s.y && gy < s.bottom()) {
            return &s;
        }
    }
    return nullptr;
}

std::optional<EdgeTransition> WorkspaceEngine::evaluate_crossing(
    const std::string& current_id,
    double local_x,
    double local_y
) const {
    const ScreenNode* cur = find_screen(current_id);
    if (!cur) return std::nullopt;

    const double cw = cur->logical_width();
    const double ch = cur->logical_height();

    Edge crossed = Edge::None;
    double overshoot = 0.0;
    if (local_x < 0.0) {
        crossed = Edge::Left;
        overshoot = -local_x;
    } else if (local_x >= cw) {
        crossed = Edge::Right;
        overshoot = local_x - cw;
    } else if (local_y < 0.0) {
        crossed = Edge::Top;
        overshoot = -local_y;
    } else if (local_y >= ch) {
        crossed = Edge::Bottom;
        overshoot = local_y - ch;
    } else {
        return std::nullopt;
    }

    if (!has_edge(cur->active_edges, crossed)) {
        return std::nullopt;
    }

    const double global_x = cur->x + clamp_d(local_x, 0.0, std::max(0.0, cw - 0.001));
    const double global_y = cur->y + clamp_d(local_y, 0.0, std::max(0.0, ch - 0.001));

    const ScreenNode* best_target = nullptr;
    double best_score = std::numeric_limits<double>::max();
    const ScreenNode* fallback_pc_target = nullptr;
    double fallback_pc_score = std::numeric_limits<double>::max();

    for (const auto& cand : screens_) {
        if (cand.id == cur->id || !cand.connected) continue;
        if (!has_edge(cand.active_edges, opposite_edge(crossed))) continue;

        double edge_dist = std::numeric_limits<double>::max();
        double span_dist = 0.0;

        if (crossed == Edge::Right) {
            edge_dist = std::abs(cand.x - cur->right());
            if (global_y < cand.y) span_dist = cand.y - global_y;
            else if (global_y > cand.bottom()) span_dist = global_y - cand.bottom();
        } else if (crossed == Edge::Left) {
            edge_dist = std::abs(cand.right() - cur->x);
            if (global_y < cand.y) span_dist = cand.y - global_y;
            else if (global_y > cand.bottom()) span_dist = global_y - cand.bottom();
        } else if (crossed == Edge::Bottom) {
            edge_dist = std::abs(cand.y - cur->bottom());
            if (global_x < cand.x) span_dist = cand.x - global_x;
            else if (global_x > cand.right()) span_dist = global_x - cand.right();
        } else if (crossed == Edge::Top) {
            edge_dist = std::abs(cand.bottom() - cur->y);
            if (global_x < cand.x) span_dist = cand.x - global_x;
            else if (global_x > cand.right()) span_dist = global_x - cand.right();
        }

        if (edge_dist <= kEdgeTolerance && span_dist <= kEdgeTolerance) {
            double score = edge_dist + span_dist;
            if (score < best_score) {
                best_score = score;
                best_target = &cand;
            }
        } else if (!cur->is_pc && cand.is_pc && edge_dist <= kEdgeTolerance) {
            // Never trap the cursor on a taller/wider remote Android screen when returning to PC.
            double score = edge_dist + span_dist;
            if (score < fallback_pc_score) {
                fallback_pc_score = score;
                fallback_pc_target = &cand;
            }
        }
    }

    if (!best_target) {
        best_target = fallback_pc_target;
    }
    if (!best_target) {
        return std::nullopt;
    }

    const double tw = best_target->logical_width();
    const double th = best_target->logical_height();
    double tx = 0.0;
    double ty = 0.0;

    if (crossed == Edge::Right) {
        tx = clamp_d(overshoot, 1.0, std::max(1.0, tw - 1.0));
        ty = clamp_d(global_y - best_target->y, 0.0, std::max(0.0, th - 0.001));
    } else if (crossed == Edge::Left) {
        tx = clamp_d(tw - std::max(1.0, overshoot), 0.0, std::max(0.0, tw - 1.0));
        ty = clamp_d(global_y - best_target->y, 0.0, std::max(0.0, th - 0.001));
    } else if (crossed == Edge::Bottom) {
        tx = clamp_d(global_x - best_target->x, 0.0, std::max(0.0, tw - 0.001));
        ty = clamp_d(overshoot, 1.0, std::max(1.0, th - 1.0));
    } else if (crossed == Edge::Top) {
        tx = clamp_d(global_x - best_target->x, 0.0, std::max(0.0, tw - 0.001));
        ty = clamp_d(th - std::max(1.0, overshoot), 0.0, std::max(0.0, th - 1.0));
    }

    EdgeTransition tr;
    tr.target_id = best_target->id;
    tr.crossed_edge = crossed;
    tr.target_logical_x = tx;
    tr.target_logical_y = ty;
    logical_to_device_coords(*best_target, tx, ty, tr.target_px_x, tr.target_px_y, tr.norm_x, tr.norm_y);
    return tr;
}

std::string WorkspaceEngine::explain_crossing_block(
    const std::string& current_id,
    double local_x,
    double local_y
) const {
    const ScreenNode* cur = find_screen(current_id);
    if (!cur) return "current_screen_not_found";

    const double cw = cur->logical_width();
    const double ch = cur->logical_height();
    Edge crossed = Edge::None;
    if (local_x < 0.0) crossed = Edge::Left;
    else if (local_x >= cw) crossed = Edge::Right;
    else if (local_y < 0.0) crossed = Edge::Top;
    else if (local_y >= ch) crossed = Edge::Bottom;
    else return "inside_bounds";

    if (!has_edge(cur->active_edges, crossed)) {
        return "current_edge_disabled";
    }

    const double global_x = cur->x + clamp_d(local_x, 0.0, std::max(0.0, cw - 0.001));
    const double global_y = cur->y + clamp_d(local_y, 0.0, std::max(0.0, ch - 0.001));

    int connected_others = 0;
    std::ostringstream oss;
    for (const auto& cand : screens_) {
        if (cand.id == cur->id) continue;
        if (!cand.connected) {
            oss << cand.id << "(disconnected) ";
            continue;
        }
        ++connected_others;
        if (!has_edge(cand.active_edges, opposite_edge(crossed))) {
            oss << cand.id << "(opp_edge_disabled) ";
            continue;
        }
        double edge_dist = 0.0;
        double span_dist = 0.0;
        if (crossed == Edge::Right) {
            edge_dist = std::abs(cand.x - cur->right());
            if (global_y < cand.y) span_dist = cand.y - global_y;
            else if (global_y > cand.bottom()) span_dist = global_y - cand.bottom();
        } else if (crossed == Edge::Left) {
            edge_dist = std::abs(cand.right() - cur->x);
            if (global_y < cand.y) span_dist = cand.y - global_y;
            else if (global_y > cand.bottom()) span_dist = global_y - cand.bottom();
        } else if (crossed == Edge::Bottom) {
            edge_dist = std::abs(cand.y - cur->bottom());
            if (global_x < cand.x) span_dist = cand.x - global_x;
            else if (global_x > cand.right()) span_dist = global_x - cand.right();
        } else if (crossed == Edge::Top) {
            edge_dist = std::abs(cand.bottom() - cur->y);
            if (global_x < cand.x) span_dist = cand.x - global_x;
            else if (global_x > cand.right()) span_dist = global_x - cand.right();
        }
        oss << cand.id << "(edge_dist=" << edge_dist << ",span_dist=" << span_dist << ") ";
    }
    if (connected_others == 0) {
        return "no_connected_target_devices " + oss.str();
    }
    return oss.str();
}

void WorkspaceEngine::logical_to_device_coords(
    const ScreenNode& screen,
    double local_x,
    double local_y,
    int& out_px_x,
    int& out_px_y,
    uint16_t& out_norm_x,
    uint16_t& out_norm_y
) {
    const double lw = std::max(1.0, screen.logical_width());
    const double lh = std::max(1.0, screen.logical_height());
    const double fx = clamp_d(local_x / lw, 0.0, 1.0);
    const double fy = clamp_d(local_y / lh, 0.0, 1.0);

    const int ow = std::max(1, screen.oriented_width_px());
    const int oh = std::max(1, screen.oriented_height_px());

    out_px_x = std::clamp(static_cast<int>(std::llround(fx * (ow - 1))), 0, ow - 1);
    out_px_y = std::clamp(static_cast<int>(std::llround(fy * (oh - 1))), 0, oh - 1);
    out_norm_x = static_cast<uint16_t>(std::clamp(std::llround(fx * 65535.0), 0LL, 65535LL));
    out_norm_y = static_cast<uint16_t>(std::clamp(std::llround(fy * 65535.0), 0LL, 65535LL));
}

std::string WorkspaceEngine::serialize_layout() const {
    std::ostringstream oss;
    for (const auto& s : screens_) {
        oss << s.id << "|"
            << s.name << "|"
            << (s.is_pc ? 1 : 0) << "|"
            << static_cast<int>(s.transport) << "|"
            << s.x << "|" << s.y << "|"
            << s.width_px << "|" << s.height_px << "|"
            << s.dpi_scale << "|"
            << static_cast<int>(s.orientation) << "|"
            << static_cast<int>(s.active_edges) << "\n";
    }
    return oss.str();
}

bool WorkspaceEngine::deserialize_layout(const std::string& text) {
    std::istringstream iss(text);
    std::string line;
    std::vector<ScreenNode> loaded;
    while (std::getline(iss, line)) {
        if (line.empty()) continue;
        std::istringstream ls(line);
        std::string tok;
        std::vector<std::string> cols;
        while (std::getline(ls, tok, '|')) {
            cols.push_back(tok);
        }
        if (cols.size() < 11 || cols[0].empty()) return false;
        int is_pc_i = 0;
        int transport_i = 0;
        int width_i = 0;
        int height_i = 0;
        int ori_i = 0;
        int edges_i = 0;
        double x_d = 0.0;
        double y_d = 0.0;
        double dpi_d = 0.0;
        if (!parse_int_exact(cols[2], is_pc_i) ||
            !parse_int_exact(cols[3], transport_i) ||
            !parse_double_exact(cols[4], x_d) ||
            !parse_double_exact(cols[5], y_d) ||
            !parse_int_exact(cols[6], width_i) ||
            !parse_int_exact(cols[7], height_i) ||
            !parse_double_exact(cols[8], dpi_d) ||
            !parse_int_exact(cols[9], ori_i) ||
            !parse_int_exact(cols[10], edges_i)) {
            return false;
        }
        if ((transport_i != 0 && transport_i != 1) ||
            width_i <= 0 || height_i <= 0 || dpi_d <= 0.0 ||
            (ori_i != 0 && ori_i != 90 && ori_i != 180 && ori_i != 270) ||
            edges_i < 0 || edges_i > static_cast<int>(Edge::All)) {
            return false;
        }
        ScreenNode n;
        n.id = cols[0];
        n.name = cols[1];
        n.is_pc = (is_pc_i != 0);
        n.transport = static_cast<TransportType>(transport_i);
        n.x = x_d;
        n.y = y_d;
        n.width_px = width_i;
        n.height_px = height_i;
        n.dpi_scale = dpi_d;
        n.orientation = static_cast<Orientation>(ori_i);
        n.active_edges = static_cast<Edge>(edges_i);
        n.connected = n.is_pc;
        loaded.push_back(std::move(n));
    }
    if (!loaded.empty()) {
        screens_ = std::move(loaded);
    }
    return true;
}

} // namespace nethrlink
