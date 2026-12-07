#include "ui/theme.hpp"
#include "qrcodegen.hpp"

namespace nethrlink::desktop::ui {

void draw_qr_code(ImDrawList* dl, ImVec2 top_left, float size_px, const std::string& data) {
    using qrcodegen::QrCode;
    const QrCode qr = QrCode::encodeText(data.c_str(), QrCode::Ecc::MEDIUM);
    const int n = qr.getSize();
    const float quiet = 2.0f;
    const float cell = size_px / (static_cast<float>(n) + quiet * 2.0f);

    // High-contrast crisp white quiet zone so phone cameras scan reliably in dark theme
    dl->AddRectFilled(
        top_left,
        ImVec2(top_left.x + size_px, top_left.y + size_px),
        IM_COL32(248, 248, 252, 255),
        8.0f
    );

    const ImU32 dark_col = IM_COL32(14, 14, 22, 255);
    for (int y = 0; y < n; ++y) {
        for (int x = 0; x < n; ++x) {
            if (qr.getModule(x, y)) {
                float x0 = top_left.x + (quiet + static_cast<float>(x)) * cell;
                float y0 = top_left.y + (quiet + static_cast<float>(y)) * cell;
                dl->AddRectFilled(ImVec2(x0, y0), ImVec2(x0 + cell + 0.35f, y0 + cell + 0.35f), dark_col);
            }
        }
    }
}

} // namespace nethrlink::desktop::ui
