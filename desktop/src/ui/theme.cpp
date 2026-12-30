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
    p.accent_primary     = ImVec4(0.231f, 0.510f, 0.965f, 1.0f); // #3B82F6
    p.accent_hover       = ImVec4(0.322f, 0.576f, 0.973f, 1.0f); // #5293F8
    p.accent_active      = ImVec4(0.145f, 0.388f, 0.922f, 1.0f);
    p.success_emerald    = ImVec4(0.204f, 0.827f, 0.600f, 1.0f); // #34D399
    p.success_btn        = ImVec4(0.098f, 0.459f, 0.337f, 1.0f);
    p.success_btn_hover  = ImVec4(0.133f, 0.569f, 0.420f, 1.0f);
    p.success_btn_active = ImVec4(0.078f, 0.380f, 0.278f, 1.0f);
    p.warning_amber      = ImVec4(0.918f, 0.702f, 0.031f, 1.0f); // #EAB308
    p.error_crimson      = ImVec4(0.937f, 0.267f, 0.267f, 1.0f); // #EF4444
    p.danger_btn         = ImVec4(0.380f, 0.130f, 0.150f, 1.0f);
    p.danger_btn_active  = ImVec4(0.750f, 0.200f, 0.220f, 1.0f);
    p.text_primary       = ImVec4(0.929f, 0.929f, 0.937f, 1.0f); // #EDEDEF
    p.text_secondary     = ImVec4(0.604f, 0.604f, 0.643f, 1.0f); // #9A9AA4
    p.text_muted         = ImVec4(0.388f, 0.388f, 0.431f, 1.0f); // #63636E
    p.grid_dot           = ImVec4(0.153f, 0.153f, 0.176f, 0.51f);
    p.modal_dim          = ImVec4(0.020f, 0.020f, 0.030f, 0.78f);
    return p;
}

ThemePalette make_light_palette() {
    ThemePalette p{};
    p.is_dark            = false;
    p.canvas_bg          = ImVec4(0.961f, 0.961f, 0.973f, 1.0f); // #F5F5F8
    p.surface_1          = ImVec4(1.000f, 1.000f, 1.000f, 1.0f); // #FFFFFF
    p.surface_2          = ImVec4(0.937f, 0.937f, 0.953f, 1.0f); // #EFEFF3
    p.surface_3          = ImVec4(0.886f, 0.886f, 0.910f, 1.0f); // #E2E2E8
    p.border_subtle      = ImVec4(0.824f, 0.824f, 0.855f, 1.0f); // #D2D2DA
    p.border_active      = ImVec4(0.631f, 0.631f, 0.675f, 1.0f); // #A1A1AC
    p.accent_primary     = ImVec4(0.145f, 0.388f, 0.922f, 1.0f); // #2563EB
    p.accent_hover       = ImVec4(0.231f, 0.510f, 0.965f, 1.0f); // #3B82F6
    p.accent_active      = ImVec4(0.114f, 0.306f, 0.847f, 1.0f);
    p.success_emerald    = ImVec4(0.020f, 0.588f, 0.412f, 1.0f); // #059669
    p.success_btn        = ImVec4(0.039f, 0.522f, 0.369f, 1.0f);
    p.success_btn_hover  = ImVec4(0.059f, 0.620f, 0.439f, 1.0f);
    p.success_btn_active = ImVec4(0.027f, 0.439f, 0.310f, 1.0f);
    p.warning_amber      = ImVec4(0.792f, 0.541f, 0.016f, 1.0f); // #CA8A04
    p.error_crimson      = ImVec4(0.863f, 0.149f, 0.149f, 1.0f); // #DC2626
    p.danger_btn         = ImVec4(0.820f, 0.180f, 0.180f, 1.0f);
    p.danger_btn_active  = ImVec4(0.690f, 0.120f, 0.120f, 1.0f);
    p.text_primary       = ImVec4(0.067f, 0.067f, 0.078f, 1.0f); // #111114
    p.text_secondary     = ImVec4(0.322f, 0.322f, 0.357f, 1.0f); // #52525B
    p.text_muted         = ImVec4(0.443f, 0.443f, 0.478f, 1.0f); // #71717A
    p.grid_dot           = ImVec4(0.631f, 0.631f, 0.675f, 0.55f);
    p.modal_dim          = ImVec4(0.080f, 0.080f, 0.100f, 0.42f);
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
    colors[ImGuiCol_PlotHistogram]        = g_palette.accent_primary;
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

    if (fs::exists(inter_path)) {
        out_fonts.sans_small = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 13.5f);
        out_fonts.sans = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 15.5f);
        out_fonts.sans_bold = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 18.5f);
        out_fonts.sans_title = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 23.0f);
        io.FontDefault = out_fonts.sans;
    } else {
        out_fonts.sans = io.Fonts->AddFontDefault();
        out_fonts.sans_small = out_fonts.sans;
        out_fonts.sans_bold = out_fonts.sans;
        out_fonts.sans_title = out_fonts.sans;
    }

    if (fs::exists(mono_path)) {
        out_fonts.mono = io.Fonts->AddFontFromFileTTF(mono_path.string().c_str(), 14.0f);
        out_fonts.mono_large = io.Fonts->AddFontFromFileTTF(mono_path.string().c_str(), 24.0f);
    } else {
        out_fonts.mono = out_fonts.sans;
        out_fonts.mono_large = out_fonts.sans_title;
    }

    ImGuiStyle& style = ImGui::GetStyle();
    style.WindowRounding = 8.0f;
    style.ChildRounding = 8.0f;
    style.FrameRounding = 6.0f;
    style.PopupRounding = 10.0f;
    style.GrabRounding = 4.0f;
    style.TabRounding = 6.0f;
    style.ScrollbarRounding = 6.0f;
    style.WindowBorderSize = 1.0f;
    style.ChildBorderSize = 1.0f;
    style.FrameBorderSize = 1.0f;
    style.ItemSpacing = ImVec2(10.0f, 8.0f);
    style.ItemInnerSpacing = ImVec2(8.0f, 6.0f);
    style.WindowPadding = ImVec2(16.0f, 16.0f);
    style.FramePadding = ImVec2(12.0f, 7.0f);
    style.ScrollbarSize = 8.0f;

    apply_theme_mode(ThemeMode::Dark, true);
}

} // namespace nethrlink::desktop::ui
