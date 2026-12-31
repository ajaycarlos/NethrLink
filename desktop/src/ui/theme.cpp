#include "ui/theme.hpp"
#include "ui/logo_rgba.hpp"
#include "ui/portal_texture.hpp"

#include <SDL_opengl.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <filesystem>
#include <string>

namespace fs = std::filesystem;

namespace nethrlink::desktop::ui {

namespace {
ThemePalette g_palette = make_obsidian_portal_palette();
GLuint g_portal_gl_tex = 0;
GLuint g_brand_logo_gl_tex = 0;

ImFont* load_ttf_or_null(ImGuiIO& io, const fs::path& path, float size_px, const ImFontConfig& cfg) {
    std::error_code ec;
    if (!fs::exists(path, ec)) return nullptr;
    return io.Fonts->AddFontFromFileTTF(path.string().c_str(), size_px, &cfg);
}

ImU32 u32_col(const ImVec4& c, float alpha_mul = 1.0f) {
    return ImGui::ColorConvertFloat4ToU32(ImVec4(c.x, c.y, c.z, std::clamp(c.w * alpha_mul, 0.0f, 1.0f)));
}
} // namespace

ThemePalette make_obsidian_portal_palette() {
    ThemePalette p{};
    p.is_dark            = true;
    p.canvas_bg          = ImVec4(0.035f, 0.035f, 0.047f, 1.0f); // #09090C Obsidian Void
    p.surface_1          = ImVec4(0.067f, 0.067f, 0.090f, 1.0f); // #111117 Obsidian Panel
    p.surface_2          = ImVec4(0.098f, 0.098f, 0.129f, 1.0f); // #191921 Elevated Surface
    p.surface_3          = ImVec4(0.145f, 0.133f, 0.200f, 1.0f); // #252233 Subtle Violet Tint
    p.border_subtle      = ImVec4(0.165f, 0.153f, 0.216f, 1.0f); // #2A2737
    p.border_active      = ImVec4(0.494f, 0.224f, 0.808f, 0.90f); // #7E39CE Portal Rim
    p.accent_primary     = ImVec4(0.753f, 0.518f, 0.988f, 1.0f); // #C084FC Luminous Lavender
    p.accent_btn         = ImVec4(0.494f, 0.133f, 0.808f, 1.0f); // #7E22CE Royal Nether Purple
    p.accent_hover       = ImVec4(0.576f, 0.200f, 0.918f, 1.0f); // #9333EA
    p.accent_active      = ImVec4(0.420f, 0.129f, 0.659f, 1.0f); // #6B21A8
    p.portal_deep        = ImVec4(0.141f, 0.031f, 0.302f, 1.0f); // #24084D
    p.portal_glow        = ImVec4(0.659f, 0.333f, 0.969f, 1.0f); // #A855F7
    p.success_emerald    = ImVec4(0.204f, 0.827f, 0.600f, 1.0f); // #34D399
    p.success_btn        = ImVec4(0.016f, 0.471f, 0.341f, 1.0f); // #047857
    p.success_btn_hover  = ImVec4(0.020f, 0.588f, 0.412f, 1.0f); // #059669
    p.success_btn_active = ImVec4(0.024f, 0.373f, 0.275f, 1.0f); // #065F46
    p.warning_amber      = ImVec4(0.984f, 0.749f, 0.141f, 1.0f); // #FBBF24
    p.error_crimson      = ImVec4(0.973f, 0.443f, 0.443f, 1.0f); // #F87171
    p.danger_btn         = ImVec4(0.725f, 0.110f, 0.110f, 1.0f); // #B91C1C
    p.danger_btn_hover   = ImVec4(0.863f, 0.149f, 0.149f, 1.0f); // #DC2626
    p.danger_btn_active  = ImVec4(0.600f, 0.106f, 0.106f, 1.0f); // #991B1B
    p.text_primary       = ImVec4(1.000f, 1.000f, 1.000f, 1.0f); // #FFFFFF High Contrast
    p.text_secondary     = ImVec4(0.894f, 0.894f, 0.906f, 1.0f); // #E4E4E7 Crisp Secondary
    p.text_muted         = ImVec4(0.631f, 0.631f, 0.667f, 1.0f); // #A1A1AA Muted Contrast
    p.grid_dot           = ImVec4(0.380f, 0.235f, 0.600f, 0.42f); // Subtle portal violet grid
    p.modal_dim          = ImVec4(0.020f, 0.015f, 0.035f, 0.82f);
    return p;
}

const ThemePalette& current_palette() {
    return g_palette;
}

void apply_obsidian_theme(const std::string& assets_dir, UiFonts& out_fonts) {
    ImGuiIO& io = ImGui::GetIO();
    io.ConfigFlags |= ImGuiConfigFlags_NavEnableKeyboard;

    ImFontConfig font_cfg;
    font_cfg.OversampleH = 2;
    font_cfg.OversampleV = 2;
    font_cfg.PixelSnapH = true;

    const fs::path fonts_dir = fs::path(assets_dir) / "fonts";
    const fs::path pjs_reg   = fonts_dir / "PlusJakartaSans-Regular.ttf";
    const fs::path pjs_med   = fonts_dir / "PlusJakartaSans-Medium.ttf";
    const fs::path pjs_semi  = fonts_dir / "PlusJakartaSans-SemiBold.ttf";
    const fs::path pjs_bold  = fonts_dir / "PlusJakartaSans-Bold.ttf";
    const fs::path pjs_ebold = fonts_dir / "PlusJakartaSans-ExtraBold.ttf";
    const fs::path inter_reg = fonts_dir / "Inter-Regular.ttf";
    const fs::path mono_reg  = fonts_dir / "JetBrainsMono-Regular.ttf";
    const fs::path mono_bold = fonts_dir / "JetBrainsMono-Bold.ttf";

    ImFont* base_fallback = load_ttf_or_null(io, pjs_reg, 15.5f, font_cfg);
    if (!base_fallback) base_fallback = load_ttf_or_null(io, inter_reg, 15.5f, font_cfg);
    if (!base_fallback) base_fallback = io.Fonts->AddFontDefault();

    out_fonts.sans = base_fallback;
    io.FontDefault = out_fonts.sans;

    out_fonts.sans_small = load_ttf_or_null(io, pjs_med, 13.5f, font_cfg);
    if (!out_fonts.sans_small) out_fonts.sans_small = load_ttf_or_null(io, inter_reg, 13.5f, font_cfg);
    if (!out_fonts.sans_small) out_fonts.sans_small = base_fallback;

    out_fonts.sans_semibold = load_ttf_or_null(io, pjs_semi, 15.5f, font_cfg);
    if (!out_fonts.sans_semibold) out_fonts.sans_semibold = base_fallback;

    out_fonts.sans_bold = load_ttf_or_null(io, pjs_bold, 17.5f, font_cfg);
    if (!out_fonts.sans_bold) out_fonts.sans_bold = out_fonts.sans_semibold;

    out_fonts.sans_bold_sm = load_ttf_or_null(io, pjs_bold, 14.0f, font_cfg);
    if (!out_fonts.sans_bold_sm) out_fonts.sans_bold_sm = out_fonts.sans_bold;

    out_fonts.sans_title = load_ttf_or_null(io, pjs_ebold, 22.0f, font_cfg);
    if (!out_fonts.sans_title) out_fonts.sans_title = out_fonts.sans_bold;

    out_fonts.sans_hero = load_ttf_or_null(io, pjs_ebold, 26.0f, font_cfg);
    if (!out_fonts.sans_hero) out_fonts.sans_hero = out_fonts.sans_title;

    out_fonts.mono = load_ttf_or_null(io, mono_reg, 14.0f, font_cfg);
    if (!out_fonts.mono) out_fonts.mono = out_fonts.sans;

    out_fonts.mono_bold = load_ttf_or_null(io, mono_bold, 14.0f, font_cfg);
    if (!out_fonts.mono_bold) out_fonts.mono_bold = out_fonts.sans_bold_sm;

    out_fonts.mono_large = load_ttf_or_null(io, mono_bold, 24.0f, font_cfg);
    if (!out_fonts.mono_large) out_fonts.mono_large = out_fonts.sans_title;

    // Unified dark Obsidian & Nether Portal style tokens
    g_palette = make_obsidian_portal_palette();
    ImGuiStyle& style = ImGui::GetStyle();
    style.WindowRounding = kRadiusMd;
    style.ChildRounding = kRadiusMd;
    style.FrameRounding = kRadiusSm;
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
    colors[ImGuiCol_ScrollbarBg]          = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);
    colors[ImGuiCol_ScrollbarGrab]        = g_palette.surface_3;
    colors[ImGuiCol_ScrollbarGrabHovered] = g_palette.border_active;
    colors[ImGuiCol_ScrollbarGrabActive]  = g_palette.accent_primary;
    colors[ImGuiCol_PlotHistogram]        = g_palette.accent_btn;
    colors[ImGuiCol_PlotHistogramHovered] = g_palette.accent_hover;
    colors[ImGuiCol_TableHeaderBg]        = g_palette.surface_2;
    colors[ImGuiCol_TableBorderStrong]    = g_palette.border_subtle;
    colors[ImGuiCol_TableBorderLight]     = g_palette.border_subtle;
    colors[ImGuiCol_TableRowBg]           = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);
    colors[ImGuiCol_TableRowBgAlt]        = ImVec4(g_palette.surface_2.x, g_palette.surface_2.y, g_palette.surface_2.z, 0.50f);
    colors[ImGuiCol_ModalWindowDimBg]     = g_palette.modal_dim;
}

void init_portal_texture() {
    if (g_portal_gl_tex == 0) {
        GLuint tex = 0;
        glGenTextures(1, &tex);
        if (tex != 0) {
            glBindTexture(GL_TEXTURE_2D, tex);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_RGBA,
                kPortalTileSize,
                kPortalTileSize,
                0,
                GL_RGBA,
                GL_UNSIGNED_BYTE,
                kPortalTileRgba32
            );
            glBindTexture(GL_TEXTURE_2D, 0);
            g_portal_gl_tex = tex;
        }
    }
    if (g_brand_logo_gl_tex == 0) {
        GLuint tex = 0;
        glGenTextures(1, &tex);
        if (tex != 0) {
            glBindTexture(GL_TEXTURE_2D, tex);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
#ifdef GL_CLAMP_TO_EDGE
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
#else
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP);
#endif
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_RGBA,
                kAppIconSize,
                kAppIconSize,
                0,
                GL_RGBA,
                GL_UNSIGNED_BYTE,
                kAppIconRgba64
            );
            glBindTexture(GL_TEXTURE_2D, 0);
            g_brand_logo_gl_tex = tex;
        }
    }
}

void shutdown_portal_texture() {
    if (g_portal_gl_tex != 0) {
        glDeleteTextures(1, &g_portal_gl_tex);
        g_portal_gl_tex = 0;
    }
    if (g_brand_logo_gl_tex != 0) {
        glDeleteTextures(1, &g_brand_logo_gl_tex);
        g_brand_logo_gl_tex = 0;
    }
}

unsigned int portal_texture_id() {
    return static_cast<unsigned int>(g_portal_gl_tex);
}

unsigned int brand_logo_texture_id() {
    return static_cast<unsigned int>(g_brand_logo_gl_tex);
}

void draw_nether_portal_card_bg(
    ImDrawList* dl,
    ImVec2 p0,
    ImVec2 p1,
    float rounding,
    float time_sec,
    bool active_glow
) {
    if (!dl || p1.x <= p0.x || p1.y <= p0.y) return;
    const ThemePalette& pal = current_palette();

    // Base dark obsidian purple backdrop
    dl->AddRectFilled(p0, p1, IM_COL32(22, 7, 46, 255), rounding);

    // Tiled GPU-accelerated 32x32 pixelated Nether Portal texture with lightweight UV drift
    if (g_portal_gl_tex != 0) {
        const float w = p1.x - p0.x;
        const float h = p1.y - p0.y;
        constexpr float kTileScreenPx = 112.0f;
        const float rep_x = w / kTileScreenPx;
        const float rep_y = h / kTileScreenPx;
        const float off_u = std::sin(time_sec * 0.42f) * 0.09f;
        const float off_v = std::fmod(time_sec * 0.035f, 1.0f);
        const ImU32 tint = active_glow ? IM_COL32(255, 255, 255, 235) : IM_COL32(220, 200, 255, 175);
        dl->AddImageRounded(
            static_cast<ImTextureID>(g_portal_gl_tex),
            p0,
            p1,
            ImVec2(off_u, off_v),
            ImVec2(off_u + rep_x, off_v + rep_y),
            tint,
            rounding
        );
    }

    // Contrast-preserving translucent obsidian scrim (darker on left text zone, open portal glow on right)
    dl->PushClipRect(p0, p1, true);
    dl->AddRectFilledMultiColor(
        p0,
        p1,
        IM_COL32(13, 6, 24, 212),
        IM_COL32(28, 10, 56, 128),
        IM_COL32(34, 12, 66, 148),
        IM_COL32(11, 5, 20, 224)
    );

    // Ultra-lightweight Nether Portal shimmer particles (4 crisp pixel sparkles)
    const float w = p1.x - p0.x;
    const float h = p1.y - p0.y;
    for (int i = 0; i < 5; ++i) {
        const float phase = time_sec * (0.9f + 0.25f * static_cast<float>(i)) + static_cast<float>(i) * 1.37f;
        const float pulse = 0.5f + 0.5f * std::sin(phase);
        const float px = p0.x + w * (0.52f + 0.42f * (0.5f + 0.5f * std::sin(static_cast<float>(i) * 2.1f + time_sec * 0.12f)));
        const float py = p0.y + h * (0.18f + 0.66f * std::fmod(0.23f * static_cast<float>(i) + time_sec * 0.04f, 1.0f));
        const int alpha = static_cast<int>((active_glow ? 170.0f : 110.0f) * pulse);
        dl->AddRectFilled(
            ImVec2(px, py),
            ImVec2(px + 4.0f, py + 4.0f),
            IM_COL32(216, 180, 254, alpha)
        );
    }
    dl->PopClipRect();

    // Subtle glowing portal rim
    const float glow_pulse = active_glow ? (0.82f + 0.18f * std::sin(time_sec * 2.4f)) : 0.62f;
    dl->AddRect(
        p0,
        p1,
        u32_col(active_glow ? pal.portal_glow : pal.border_active, glow_pulse),
        rounding,
        0,
        active_glow ? 1.8f : 1.2f
    );
}

void PortalDragOverlayState::clear() noexcept {
    for (auto& p : particles) {
        p.alive = false;
    }
    next_slot = 0;
    last_spawn_time = -1.0f;
    last_spawn_x = -1000.0f;
    last_spawn_y = -1000.0f;
}

void PortalDragOverlayState::notify_move(float x, float y, float time_sec) noexcept {
    const float dx = x - last_spawn_x;
    const float dy = y - last_spawn_y;
    const float dist_sq = dx * dx + dy * dy;
    const bool time_ready = (last_spawn_time < 0.0f) || ((time_sec - last_spawn_time) >= 0.042f);
    if (!time_ready && dist_sq < 144.0f) {
        return;
    }
    last_spawn_time = time_sec;
    last_spawn_x = x;
    last_spawn_y = y;

    auto next_unit = [this]() noexcept -> float {
        uint32_t s = rng_state;
        s ^= s << 13;
        s ^= s >> 17;
        s ^= s << 5;
        rng_state = s;
        return static_cast<float>(s & 0x00FFFFFFu) / static_cast<float>(0x01000000u);
    };

    const int count = (dist_sq >= 784.0f) ? 2 : 1;
    for (int i = 0; i < count; ++i) {
        PortalDragParticle& p = particles[next_slot];
        next_slot = (next_slot + 1) % kMaxParticles;
        const float angle = next_unit() * 6.2831853f;
        const float speed = 16.0f + next_unit() * 34.0f;
        p.x = x + (next_unit() - 0.5f) * 14.0f;
        p.y = y + (next_unit() - 0.5f) * 14.0f;
        p.vx = std::cos(angle) * speed * 0.55f;
        p.vy = std::sin(angle) * speed * 0.35f - (14.0f + next_unit() * 18.0f);
        p.size = 2.5f + next_unit() * 2.2f;
        p.age = 0.0f;
        p.max_age = 0.45f + next_unit() * 0.35f;
        const float c = next_unit();
        p.color_idx = (c < 0.28f) ? 0u : ((c < 0.68f) ? 1u : 2u);
        p.alive = true;
    }
}

void PortalDragOverlayState::update(float dt) noexcept {
    if (dt <= 0.0f) return;
    const float clamped_dt = std::min(dt, 0.05f);
    for (auto& p : particles) {
        if (!p.alive) continue;
        p.age += clamped_dt;
        if (p.age >= p.max_age) {
            p.alive = false;
            continue;
        }
        p.x += p.vx * clamped_dt;
        p.y += p.vy * clamped_dt;
        p.vx *= 0.96f;
        p.vy *= 0.96f;
    }
}

void render_transfers_portal_drag_overlay(
    ImDrawList* dl,
    ImVec2 p0,
    ImVec2 p1,
    float time_sec,
    const PortalDragOverlayState& state,
    ImFont* label_font
) {
    if (!dl || p1.x <= p0.x || p1.y <= p0.y) return;
    const float w = p1.x - p0.x;
    const float h = p1.y - p0.y;
    const float pulse = 0.85f + 0.15f * std::sin(time_sec * 3.2f);

    dl->PushClipRect(p0, p1, true);

    // Lightweight translucent violet wash
    dl->AddRectFilledMultiColor(
        p0,
        p1,
        IM_COL32(42, 10, 82, static_cast<int>(76.0f * pulse)),
        IM_COL32(72, 18, 128, static_cast<int>(64.0f * pulse)),
        IM_COL32(52, 12, 98, static_cast<int>(82.0f * pulse)),
        IM_COL32(30, 7, 64, static_cast<int>(72.0f * pulse))
    );

    // Reuse existing 32x32 pixelated Nether Portal texture (no heavy shaders)
    if (g_portal_gl_tex != 0) {
        constexpr float kTileA = 144.0f;
        const float rep_ax = w / kTileA;
        const float rep_ay = h / kTileA;
        const float off_au = std::sin(time_sec * 0.45f) * 0.08f;
        const float off_av = std::fmod(time_sec * 0.06f, 1.0f);
        dl->AddImage(
            static_cast<ImTextureID>(g_portal_gl_tex),
            p0,
            p1,
            ImVec2(off_au, off_av),
            ImVec2(off_au + rep_ax, off_av + rep_ay),
            IM_COL32(216, 172, 255, static_cast<int>(72.0f * pulse))
        );

        constexpr float kTileB = 224.0f;
        const float rep_bx = w / kTileB;
        const float rep_by = h / kTileB;
        const float off_bu = std::fmod(-time_sec * 0.035f, 1.0f);
        const float off_bv = std::cos(time_sec * 0.32f) * 0.06f;
        dl->AddImage(
            static_cast<ImTextureID>(g_portal_gl_tex),
            p0,
            p1,
            ImVec2(off_bu, off_bv),
            ImVec2(off_bu + rep_bx, off_bv + rep_by),
            IM_COL32(244, 224, 255, static_cast<int>(34.0f * pulse))
        );
    }

    // Inner glowing portal frame
    const ImVec2 f0(p0.x + 8.0f, p0.y + 8.0f);
    const ImVec2 f1(p1.x - 8.0f, p1.y - 8.0f);
    dl->AddRect(
        f0,
        f1,
        IM_COL32(192, 132, 252, static_cast<int>(185.0f * pulse)),
        10.0f,
        0,
        2.0f
    );
    dl->AddRect(
        ImVec2(f0.x + 4.0f, f0.y + 4.0f),
        ImVec2(f1.x - 4.0f, f1.y - 4.0f),
        IM_COL32(243, 232, 255, static_cast<int>(70.0f * pulse)),
        7.0f,
        0,
        1.0f
    );

    // Subtle bounded white / lavender / purple square pixel particles
    for (const auto& p : state.particles) {
        if (!p.alive) continue;
        const float t = std::clamp(p.age / p.max_age, 0.0f, 1.0f);
        const float fade = (1.0f - t) * (1.0f - t);
        const int alpha = static_cast<int>(195.0f * fade);
        if (alpha <= 2) continue;
        const ImU32 col = (p.color_idx == 0u)
            ? IM_COL32(252, 248, 255, alpha)
            : ((p.color_idx == 1u)
                ? IM_COL32(216, 180, 254, alpha)
                : IM_COL32(168, 85, 247, alpha));
        const float hs = p.size * 0.5f;
        dl->AddRectFilled(
            ImVec2(p.x - hs, p.y - hs),
            ImVec2(p.x + hs, p.y + hs),
            col
        );
    }

    // Minimal centered drop cue badge
    const char* cue = "Drop files to send";
    ImFont* font = label_font ? label_font : ImGui::GetFont();
    const float font_sz = font ? font->FontSize : ImGui::GetFontSize();
    const ImVec2 tsz = font ? font->CalcTextSizeA(font_sz, FLT_MAX, 0.0f, cue) : ImGui::CalcTextSize(cue);
    const float pad_x = 18.0f;
    const float pad_y = 10.0f;
    const ImVec2 cx(p0.x + w * 0.5f, p0.y + h * 0.5f);
    const ImVec2 b0(cx.x - tsz.x * 0.5f - pad_x, cx.y - tsz.y * 0.5f - pad_y);
    const ImVec2 b1(cx.x + tsz.x * 0.5f + pad_x, cx.y + tsz.y * 0.5f + pad_y);
    dl->AddRectFilled(b0, b1, IM_COL32(18, 8, 34, 215), 10.0f);
    dl->AddRect(b0, b1, IM_COL32(216, 180, 254, static_cast<int>(190.0f * pulse)), 10.0f, 0, 1.4f);
    dl->AddText(
        font,
        font_sz,
        ImVec2(cx.x - tsz.x * 0.5f, cx.y - tsz.y * 0.5f),
        IM_COL32(248, 242, 255, 240),
        cue
    );

    dl->PopClipRect();
}

} // namespace nethrlink::desktop::ui
