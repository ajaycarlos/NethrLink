#pragma once

#include <cstdint>
#include <string>

namespace nethrlink {

enum class Edge : uint8_t {
    None   = 0,
    Left   = 1 << 0,
    Right  = 1 << 1,
    Top    = 1 << 2,
    Bottom = 1 << 3,
    All    = Left | Right | Top | Bottom,
};

constexpr Edge operator|(Edge a, Edge b) noexcept {
    return static_cast<Edge>(static_cast<uint8_t>(a) | static_cast<uint8_t>(b));
}

constexpr Edge operator&(Edge a, Edge b) noexcept {
    return static_cast<Edge>(static_cast<uint8_t>(a) & static_cast<uint8_t>(b));
}

constexpr Edge& operator|=(Edge& a, Edge b) noexcept {
    a = a | b;
    return a;
}

constexpr bool has_edge(Edge mask, Edge e) noexcept {
    return (static_cast<uint8_t>(mask) & static_cast<uint8_t>(e)) != 0;
}

constexpr Edge opposite_edge(Edge e) noexcept {
    switch (e) {
        case Edge::Left: return Edge::Right;
        case Edge::Right: return Edge::Left;
        case Edge::Top: return Edge::Bottom;
        case Edge::Bottom: return Edge::Top;
        default: return Edge::None;
    }
}

enum class TransportType : uint8_t {
    Local = 0,
    UsbAdb = 1,
};

enum class Orientation : uint16_t {
    Deg0   = 0,
    Deg90  = 90,
    Deg180 = 180,
    Deg270 = 270,
};

constexpr Orientation normalize_orientation(uint16_t deg) noexcept {
    switch (deg % 360) {
        case 90:  return Orientation::Deg90;
        case 180: return Orientation::Deg180;
        case 270: return Orientation::Deg270;
        default:  return Orientation::Deg0;
    }
}

enum class MouseButton : uint8_t {
    Left    = 1,
    Right   = 2,
    Middle  = 3,
    Back    = 4,
    Forward = 5,
};

enum class Modifiers : uint8_t {
    None  = 0,
    Shift = 1 << 0,
    Ctrl  = 1 << 1,
    Alt   = 1 << 2,
    Super = 1 << 3,
};

constexpr Modifiers operator|(Modifiers a, Modifiers b) noexcept {
    return static_cast<Modifiers>(static_cast<uint8_t>(a) | static_cast<uint8_t>(b));
}

constexpr Modifiers operator&(Modifiers a, Modifiers b) noexcept {
    return static_cast<Modifiers>(static_cast<uint8_t>(a) & static_cast<uint8_t>(b));
}

constexpr bool has_modifier(Modifiers mask, Modifiers m) noexcept {
    return (static_cast<uint8_t>(mask) & static_cast<uint8_t>(m)) != 0;
}

// Canonical USB HID-like usage / portable key codes shared across Linux, Windows, and Android.
enum class KeyCode : uint16_t {
    Unknown = 0,
    A = 4, B, C, D, E, F, G, H, I, J, K, L, M,
    N, O, P, Q, R, S, T, U, V, W, X, Y, Z,
    Num1 = 30, Num2, Num3, Num4, Num5, Num6, Num7, Num8, Num9, Num0,
    Enter = 40,
    Escape = 41,
    Backspace = 42,
    Tab = 43,
    Space = 44,
    Minus = 45,
    Equal = 46,
    LeftBracket = 47,
    RightBracket = 48,
    Backslash = 49,
    Semicolon = 51,
    Apostrophe = 52,
    Grave = 53,
    Comma = 54,
    Period = 55,
    Slash = 56,
    CapsLock = 57,
    F1 = 58, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12,
    PrintScreen = 70,
    ScrollLock = 71,
    Pause = 72,
    Insert = 73,
    Home = 74,
    PageUp = 75,
    Delete = 76,
    End = 77,
    PageDown = 78,
    Right = 79,
    Left = 80,
    Down = 81,
    Up = 82,
    LeftCtrl = 224,
    LeftShift = 225,
    LeftAlt = 226,
    LeftSuper = 227,
    RightCtrl = 228,
    RightShift = 229,
    RightAlt = 230,
    RightSuper = 231,
    // Android convenience / media keys
    VolumeUp = 240,
    VolumeDown = 241,
    Mute = 242,
    MediaPlayPause = 243,
    BrowserBack = 244,
    AppHome = 245,
    AppSwitch = 246,
};

struct ScreenNode {
    std::string id;
    std::string name;
    bool is_pc = false;
    TransportType transport = TransportType::Local;

    // Top-left position in logical workspace coordinates
    double x = 0.0;
    double y = 0.0;

    // Native physical resolution in pixels (before orientation rotation)
    int width_px = 1920;
    int height_px = 1080;

    // DPI scale factor (e.g., 1.0, 1.25, 2.0, 3.0)
    double dpi_scale = 1.0;

    Orientation orientation = Orientation::Deg0;
    Edge active_edges = Edge::All;
    bool connected = true;
    double latency_ms = 0.0;

    int oriented_width_px() const noexcept {
        return (orientation == Orientation::Deg90 || orientation == Orientation::Deg270)
            ? height_px
            : width_px;
    }

    int oriented_height_px() const noexcept {
        return (orientation == Orientation::Deg90 || orientation == Orientation::Deg270)
            ? width_px
            : height_px;
    }

    double logical_width() const noexcept {
        double scale = dpi_scale > 0.05 ? dpi_scale : 1.0;
        return static_cast<double>(oriented_width_px()) / scale;
    }

    double logical_height() const noexcept {
        double scale = dpi_scale > 0.05 ? dpi_scale : 1.0;
        return static_cast<double>(oriented_height_px()) / scale;
    }

    double right() const noexcept { return x + logical_width(); }
    double bottom() const noexcept { return y + logical_height(); }
};

} // namespace nethrlink
