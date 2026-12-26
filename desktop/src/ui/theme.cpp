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

    ImVec4* colors = style.Colors;
    colors[ImGuiCol_WindowBg]             = kColCanvasBg;
    colors[ImGuiCol_ChildBg]              = kColSurface1;
    colors[ImGuiCol_PopupBg]              = kColSurface1;
    colors[ImGuiCol_Border]               = kColBorderSubtle;
    colors[ImGuiCol_BorderShadow]         = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);
    colors[ImGuiCol_Text]                 = kColTextPrimary;
    colors[ImGuiCol_TextDisabled]         = kColTextMuted;
    colors[ImGuiCol_FrameBg]              = kColSurface2;
    colors[ImGuiCol_FrameBgHovered]       = kColSurface3;
    colors[ImGuiCol_FrameBgActive]        = kColBorderActive;
    colors[ImGuiCol_TitleBg]              = kColCanvasBg;
    colors[ImGuiCol_TitleBgActive]        = kColSurface1;
    colors[ImGuiCol_Button]               = kColSurface2;
    colors[ImGuiCol_ButtonHovered]        = kColSurface3;
    colors[ImGuiCol_ButtonActive]         = kColBorderActive;
    colors[ImGuiCol_Header]               = kColSurface2;
    colors[ImGuiCol_HeaderHovered]        = kColSurface3;
    colors[ImGuiCol_HeaderActive]         = kColBorderActive;
    colors[ImGuiCol_CheckMark]            = kColAccentPrimary;
    colors[ImGuiCol_SliderGrab]           = kColAccentPrimary;
    colors[ImGuiCol_SliderGrabActive]     = kColAccentHover;
    colors[ImGuiCol_Separator]            = kColBorderSubtle;
    colors[ImGuiCol_ScrollbarBg]          = ImVec4(0.035f, 0.035f, 0.043f, 0.0f);
    colors[ImGuiCol_ScrollbarGrab]        = kColSurface3;
    colors[ImGuiCol_ScrollbarGrabHovered] = kColBorderActive;
    colors[ImGuiCol_ScrollbarGrabActive]  = kColAccentPrimary;
    colors[ImGuiCol_ModalWindowDimBg]     = ImVec4(0.02f, 0.02f, 0.03f, 0.78f);
}

} // namespace nethrlink::desktop::ui
