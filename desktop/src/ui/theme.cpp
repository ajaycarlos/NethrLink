#include "ui/theme.hpp"

#include <filesystem>

namespace fs = std::filesystem;

namespace nethrlink::desktop::ui {

void apply_nether_portal_theme(const std::string& assets_dir, UiFonts& out_fonts) {
    ImGuiIO& io = ImGui::GetIO();
    io.ConfigFlags |= ImGuiConfigFlags_NavEnableKeyboard;

    fs::path inter_path = fs::path(assets_dir) / "fonts" / "Inter-Regular.ttf";
    fs::path mono_path = fs::path(assets_dir) / "fonts" / "JetBrainsMono-Regular.ttf";

    if (fs::exists(inter_path)) {
        out_fonts.sans = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 16.0f);
        out_fonts.sans_bold = io.Fonts->AddFontFromFileTTF(inter_path.string().c_str(), 20.0f);
    } else {
        out_fonts.sans = io.Fonts->AddFontDefault();
        out_fonts.sans_bold = out_fonts.sans;
    }

    if (fs::exists(mono_path)) {
        out_fonts.mono = io.Fonts->AddFontFromFileTTF(mono_path.string().c_str(), 15.0f);
    } else {
        out_fonts.mono = out_fonts.sans;
    }

    ImGuiStyle& style = ImGui::GetStyle();
    style.WindowRounding = 10.0f;
    style.ChildRounding = 10.0f;
    style.FrameRounding = 8.0f;
    style.PopupRounding = 10.0f;
    style.GrabRounding = 6.0f;
    style.TabRounding = 6.0f;
    style.ScrollbarRounding = 8.0f;
    style.WindowBorderSize = 1.0f;
    style.ChildBorderSize = 1.0f;
    style.FrameBorderSize = 1.0f;
    style.ItemSpacing = ImVec2(10.0f, 8.0f);
    style.WindowPadding = ImVec2(14.0f, 14.0f);
    style.FramePadding = ImVec2(12.0f, 7.0f);

    ImVec4* colors = style.Colors;
    colors[ImGuiCol_WindowBg]         = kColObsidianBg;
    colors[ImGuiCol_ChildBg]          = kColObsidianSurface;
    colors[ImGuiCol_PopupBg]          = kColObsidianSurface;
    colors[ImGuiCol_Border]           = kColObsidianBorder;
    colors[ImGuiCol_Text]             = kColTextPrimary;
    colors[ImGuiCol_TextDisabled]     = kColTextMuted;
    colors[ImGuiCol_FrameBg]          = ImVec4(0.10f, 0.10f, 0.14f, 1.0f);
    colors[ImGuiCol_FrameBgHovered]   = ImVec4(0.15f, 0.14f, 0.22f, 1.0f);
    colors[ImGuiCol_FrameBgActive]    = ImVec4(0.22f, 0.15f, 0.34f, 1.0f);
    colors[ImGuiCol_TitleBg]          = kColObsidianBg;
    colors[ImGuiCol_TitleBgActive]    = kColObsidianSurface;
    colors[ImGuiCol_Button]           = ImVec4(0.28f, 0.13f, 0.42f, 1.0f);
    colors[ImGuiCol_ButtonHovered]    = kColPortalViolet;
    colors[ImGuiCol_ButtonActive]     = kColPortalMagenta;
    colors[ImGuiCol_Header]           = ImVec4(0.26f, 0.12f, 0.38f, 0.85f);
    colors[ImGuiCol_HeaderHovered]    = kColPortalViolet;
    colors[ImGuiCol_HeaderActive]     = kColPortalMagenta;
    colors[ImGuiCol_CheckMark]        = kColActiveEmerald;
    colors[ImGuiCol_SliderGrab]       = kColPortalMagenta;
    colors[ImGuiCol_SliderGrabActive] = kColActiveEmerald;
    colors[ImGuiCol_Separator]        = kColObsidianBorder;
    colors[ImGuiCol_ModalWindowDimBg] = ImVec4(0.02f, 0.02f, 0.04f, 0.78f);
}

} // namespace nethrlink::desktop::ui
