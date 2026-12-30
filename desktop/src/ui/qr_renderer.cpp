#include "ui/theme.hpp"
#include "qrcodegen.hpp"

namespace nethrlink::desktop::ui {

void draw_qr_code(ImDrawList* dl, ImVec2 top_left, float size_px, const std::string& data) {
    using qrcodegen::QrCode;
    const QrCode qr = QrCode::encodeText(data.c_str(), QrCode::Ecc::MEDIUM);
    const int n = qr.getSize();
    const float quiet = 2.0f;
    const float cell = size_px / (static_cast<float>(n) + quiet * 2.0f);
    const ImVec2 bottom_right(top_left.x + size_px, top_left.y + size_px);

    // Animated Nether Portal background with dark contrast scrim so white modules stay crisp & scannable
    const float anim_sec = static_cast<float>(ImGui::GetTime());
    draw_nether_portal_card_bg(dl, top_left, bottom_right, 10.0f, anim_sec, true);
    dl->AddRectFilled(top_left, bottom_right, IM_COL32(12, 4, 28, 135), 10.0f);
    dl->AddRect(top_left, bottom_right, IM_COL32(192, 132, 252, 210), 10.0f, 0, 1.5f);

    const ImU32 white_col = IM_COL32(255, 255, 255, 255);
    for (int y = 0; y < n; ++y) {
        for (int x = 0; x < n; ++x) {
            if (qr.getModule(x, y)) {
                float x0 = top_left.x + (quiet + static_cast<float>(x)) * cell;
                float y0 = top_left.y + (quiet + static_cast<float>(y)) * cell;
                dl->AddRectFilled(ImVec2(x0, y0), ImVec2(x0 + cell + 0.35f, y0 + cell + 0.35f), white_col);
            }
        }
    }
}

} // namespace nethrlink::desktop::ui
