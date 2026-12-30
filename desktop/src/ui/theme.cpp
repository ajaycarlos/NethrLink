#include "ui/theme.hpp"

#include <algorithm>
#include <array>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <string>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#endif

namespace fs = std::filesystem;

namespace nethrlink::desktop::ui {

namespace {
ThemePalette g_palette = make_dark_palette();
} // namespace

ThemePalette make_dark_palette() {
    ThemePalette p{};
    p.is_dark            = true;
    p.canvas_bg          = ImVec4(0.035f, 0.035f, 0.043f, 1.0f); // #09090B
    p.surface_1          = ImVec4(0.067f, 0.067f, 0.078f, 1.0f); // #111114
    p.surface_2          = ImVec4(0.094f, 0.094f, 0.110f, 1.0f); // #18181C
    p.surface_3          = ImVec4(0.133f, 0.133f, 0.157f, 1.0f); // #222228
    p.border_subtle      = ImVec4(0.153f, 0.153f, 0.176f, 1.0f); // #27272D
    p.border_active      = ImVec4(0.247f, 0.247f, 0.282f, 1.0f); // #3F3F48
    p.accent_primary     = ImVec4(0.376f, 0.647f, 0.980f, 1.0f); // #60A5FA (AA+ text/icon on dark)
    p.accent_btn         = ImVec4(0.145f, 0.388f, 0.922f, 1.0f); // #2563EB (5.17:1 with #FFFFFF)
    p.accent_hover       = ImVec4(0.231f, 0.510f, 0.965f, 1.0f); // #3B82F6
    p.accent_active      = ImVec4(0.114f, 0.306f, 0.847f, 1.0f); // #1D4ED8
    p.success_emerald    = ImVec4(0.204f, 0.827f, 0.600f, 1.0f); // #34D399
    p.success_btn        = ImVec4(0.016f, 0.471f, 0.341f, 1.0f); // #047857 (5.48:1 with #FFFFFF)
    p.success_btn_hover  = ImVec4(0.020f, 0.588f, 0.412f, 1.0f); // #059669
    p.success_btn_active = ImVec4(0.024f, 0.373f, 0.275f, 1.0f); // #065F46
    p.warning_amber      = ImVec4(0.984f, 0.749f, 0.141f, 1.0f); // #FBBF24
    p.error_crimson      = ImVec4(0.973f, 0.443f, 0.443f, 1.0f); // #F87171
    p.danger_btn         = ImVec4(0.725f, 0.110f, 0.110f, 1.0f); // #B91C1C
    p.danger_btn_hover   = ImVec4(0.863f, 0.149f, 0.149f, 1.0f); // #DC2626
    p.danger_btn_active  = ImVec4(0.600f, 0.106f, 0.106f, 1.0f); // #991B1B
    p.text_primary       = ImVec4(0.957f, 0.957f, 0.965f, 1.0f); // #F4F4F6
    p.text_secondary     = ImVec4(0.631f, 0.631f, 0.667f, 1.0f); // #A1A1AA
    p.text_muted         = ImVec4(0.522f, 0.522f, 0.580f, 1.0f); // #858594 (4.7:1+ on #111114/#18181C)
    p.grid_dot           = ImVec4(0.200f, 0.200f, 0.235f, 0.55f);
    p.modal_dim          = ImVec4(0.020f, 0.020f, 0.030f, 0.78f);
    return p;
}

ThemePalette make_light_palette() {
    ThemePalette p{};
    p.is_dark            = false;
    p.canvas_bg          = ImVec4(0.957f, 0.961f, 0.969f, 1.0f); // #F4F5F7
    p.surface_1          = ImVec4(1.000f, 1.000f, 1.000f, 1.0f); // #FFFFFF
    p.surface_2          = ImVec4(0.925f, 0.933f, 0.949f, 1.0f); // #ECEEF2
    p.surface_3          = ImVec4(0.882f, 0.894f, 0.918f, 1.0f); // #E1E4EA
    p.border_subtle      = ImVec4(0.816f, 0.831f, 0.863f, 1.0f); // #D0D4DC
    p.border_active      = ImVec4(0.612f, 0.639f, 0.690f, 1.0f); // #9CA3B0
    p.accent_primary     = ImVec4(0.145f, 0.388f, 0.922f, 1.0f); // #2563EB (5.17:1 on white)
    p.accent_btn         = ImVec4(0.145f, 0.388f, 0.922f, 1.0f); // #2563EB
    p.accent_hover       = ImVec4(0.114f, 0.306f, 0.847f, 1.0f); // #1D4ED8
    p.accent_active      = ImVec4(0.118f, 0.251f, 0.686f, 1.0f); // #1E40AF
    p.success_emerald    = ImVec4(0.016f, 0.471f, 0.341f, 1.0f); // #047857
    p.success_btn        = ImVec4(0.016f, 0.471f, 0.341f, 1.0f);
    p.success_btn_hover  = ImVec4(0.020f, 0.588f, 0.412f, 1.0f);
    p.success_btn_active = ImVec4(0.024f, 0.373f, 0.275f, 1.0f);
    p.warning_amber      = ImVec4(0.706f, 0.325f, 0.035f, 1.0f); // #B45309 (5.02:1 on white)
    p.error_crimson      = ImVec4(0.863f, 0.149f, 0.149f, 1.0f); // #DC2626
    p.danger_btn         = ImVec4(0.863f, 0.149f, 0.149f, 1.0f);
    p.danger_btn_hover   = ImVec4(0.725f, 0.110f, 0.110f, 1.0f);
    p.danger_btn_active  = ImVec4(0.600f, 0.106f, 0.106f, 1.0f);
    p.text_primary       = ImVec4(0.067f, 0.075f, 0.094f, 1.0f); // #111318
    p.text_secondary     = ImVec4(0.290f, 0.310f, 0.353f, 1.0f); // #4A4F5A
    p.text_muted         = ImVec4(0.392f, 0.412f, 0.459f, 1.0f); // #646975 (4.7:1+ on white/#ECEEF2)
    p.grid_dot           = ImVec4(0.612f, 0.639f, 0.690f, 0.55f);
    p.modal_dim          = ImVec4(0.067f, 0.075f, 0.094f, 0.45f);
    return p;
}

const ThemePalette& current_palette() {
    return g_palette;
}

bool detect_system_dark_mode() {
#ifdef _WIN32
    DWORD light_value = 0;
    DWORD data_size = sizeof(light_value);
    LONG rc = RegGetValueA(
        HKEY_CURRENT_USER,
        "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
        "AppsUseLightTheme",
        RRF_RT_REG_DWORD,
        nullptr,
        &light_value,
        &data_size
    );
    if (rc == ERROR_SUCCESS) {
        return light_value == 0;
    }
    return true;
#else
    if (const char* gtk_theme = std::getenv("GTK_THEME")) {
        std::string lower(gtk_theme);
        std::transform(lower.begin(), lower.end(), lower.begin(), [](unsigned char c) {
            return static_cast<char>(std::tolower(c));
        });
        if (lower.find("light") != std::string::npos) return false;
        if (lower.find("dark") != std::string::npos) return true;
    }
    FILE* pipe = popen("gsettings get org.gnome.desktop.interface color-scheme 2>/dev/null", "r");
    if (pipe) {
        std::array<char, 128> buf{};
        std::string out;
        while (std::fgets(buf.data(), static_cast<int>(buf.size()), pipe) != nullptr) {
            out += buf.data();
        }
        pclose(pipe);
        if (out.find("prefer-light") != std::string::npos) return false;
        if (out.find("prefer-dark") != std::string::npos) return true;
    }
    return true;
#endif
}

void apply_theme_mode(ThemeMode mode, bool system_is_dark) {
    const bool use_dark = (mode == ThemeMode::Dark) || (mode == ThemeMode::System && system_is_dark);
    g_palette = use_dark ? make_dark_palette() : make_light_palette();

    ImGuiStyle& style = ImGui::GetStyle();
    ImVec4* colors = style.Colors;
    colors[ImGuiCol_WindowBg]             = g_palette.canvas_bg;
    colors[ImGuiCol_ChildBg]              = g_palette.surface_1;
    colors[ImGuiCol_PopupBg]              = g_palette.surface_1;
    colors[ImGuiCol_Border]               = g_palette.border_subtle;
    colors[ImGuiCol_BorderShadow]         = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);
    colors[ImGuiCol_Text]                 = g_palette.text_primary;
    colors[ImGuiCol_TextDisabled]         = g_palette.text_muted;
    colors[ImGuiCol_FrameBg]              = g_palette.surface_2;
    colors[ImGuiCol_FrameBgHovered]       = g_palette.surface_3;
    colors[ImGuiCol_FrameBgActive]        = g_palette.border_active;
    colors[ImGuiCol_TitleBg]              = g_palette.canvas_bg;
    colors[ImGuiCol_TitleBgActive]        = g_palette.surface_1;
    colors[ImGuiCol_Button]               = g_palette.surface_2;
    colors[ImGuiCol_ButtonHovered]        = g_palette.surface_3;
    colors[ImGuiCol_ButtonActive]         = g_palette.border_active;
    colors[ImGuiCol_Header]               = g_palette.surface_2;
    colors[ImGuiCol_HeaderHovered]        = g_palette.surface_3;
    colors[ImGuiCol_HeaderActive]         = g_palette.border_active;
    colors[ImGuiCol_CheckMark]            = g_palette.accent_primary;
    colors[ImGuiCol_SliderGrab]           = g_palette.accent_primary;
    colors[ImGuiCol_SliderGrabActive]     = g_palette.accent_hover;
    colors[ImGuiCol_Separator]            = g_palette.border_subtle;
    colors[ImGuiCol_ScrollbarBg]          = ImVec4(g_palette.canvas_bg.x, g_palette.canvas_bg.y, g_palette.canvas_bg.z, 0.0f);
    colors[ImGuiCol_ScrollbarGrab]        = g_palette.surface_3;
    colors[ImGuiCol_ScrollbarGrabHovered] = g_palette.border_active;
    colors[ImGuiCol_ScrollbarGrabActive]  = g_palette.accent_primary;
    colors[ImGuiCol_PlotHistogram]        = g_palette.accent_btn;
    colors[ImGuiCol_PlotHistogramHovered] = g_palette.accent_hover;
    colors[ImGuiCol_TableHeaderBg]        = g_palette.surface_2;
    colors[ImGuiCol_TableBorderStrong]    = g_palette.border_subtle;
    colors[ImGuiCol_TableBorderLight]     = g_palette.border_subtle;
    colors[ImGuiCol_TableRowBg]           = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);
    colors[ImGuiCol_TableRowBgAlt]        = ImVec4(g_palette.surface_2.x, g_palette.surface_2.y, g_palette.surface_2.z, 0.45f);
    colors[ImGuiCol_ModalWindowDimBg]     = g_palette.modal_dim;
}

void apply_obsidian_theme(const std::string& assets_dir, UiFonts& out_fonts) {
    ImGuiIO& io = ImGui::GetIO();
    io.ConfigFlags |= ImGuiConfigFlags_NavEnableKeyboard;

    fs::path inter_path = fs::path(assets_dir) / "fonts" / "Inter-Regular.ttf";
    fs::path mono_path = fs::path(assets_dir) / "fonts" / "JetBrainsMono-Regular.ttf";

    // Strict 4px/8px type scale: 12, 14, 16, 20 (sans) and 13, 24 (mono)
    if (fs::exists(inter_path)) {
        out_fonts.sans_small = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 12.0f);
        out_fonts.sans       = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 14.0f);
        out_fonts.sans_bold  = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 16.0f);
        out_fonts.sans_title = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 20.0f);
        io.FontDefault = out_fonts.sans;
    } else {
        out_fonts.sans = io.Fonts->AddFontDefault();
        out_fonts.sans_small = out_fonts.sans;
        out_fonts.sans_bold = out_fonts.sans;
        out_fonts.sans_title = out_fonts.sans;
    }

    if (fs::exists(mono_path)) {
        out_fonts.mono = io.Fonts->AddFontFromFileTTF(mono_path.string().c_str(), 13.0f);
        out_fonts.mono_large = io.Fonts->AddFontFromFileTTF(mono_path.string().c_str(), 24.0f);
    } else {
        out_fonts.mono = out_fonts.sans;
        out_fonts.mono_large = out_fonts.sans_title;
    }

    // Strict 4px / 8px Fluent 2 spacing & corner rhythm (no mixed odd scales)
    ImGuiStyle& style = ImGui::GetStyle();
    style.WindowRounding = kRadiusMd;
    style.ChildRounding = kRadiusMd;
    style.FrameRounding = kRadiusMd;
    style.PopupRounding = kRadiusMd;
    style.GrabRounding = kRadiusSm;
    style.TabRounding = kRadiusMd;
    style.ScrollbarRounding = kRadiusSm;
    style.WindowBorderSize = 1.0f;
    style.ChildBorderSize = 1.0f;
    style.FrameBorderSize = 1.0f;
    style.ItemSpacing = ImVec2(kSpace8, kSpace8);
    style.ItemInnerSpacing = ImVec2(kSpace8, kSpace4);
    style.WindowPadding = ImVec2(kSpace16, kSpace16);
    style.FramePadding = ImVec2(kSpace12, kSpace8);
    style.ScrollbarSize = kSpace8;

    apply_theme_mode(ThemeMode::Dark, true);
}

} // namespace nethrlink::desktop::ui
