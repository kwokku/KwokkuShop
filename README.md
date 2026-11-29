# KwokkuShop v1.0.0

Plugin Shop & Sell GUI hỗ trợ **Vault** dành cho **Paper / Purpur 1.21.x**.

## Tính năng chính
- `/shop`: Mở menu cửa hàng theo danh mục (Khoáng sản, Nông sản, Khối xây dựng), chuột trái mua 1 cái, chuột phải mua 1 stack (64).
- `/shop reload`: Tải lại `config.yml` ngay trong game (yêu cầu quyền `kwokkushop.admin`).
- `/sell hand`: Bán vật phẩm đang cầm trên tay.
- `/sell all`: Bán toàn bộ vật phẩm có trong bảng giá ở túi đồ (tự động bỏ qua đồ đã đổi tên, có lore hoặc phù phép để tránh bán nhầm đồ quý).
- `/sell gui` (hoặc `/sell`): Mở rương kéo thả đồ vào, đóng rương lại là tự quy đổi thành tiền và trả lại đồ không bán được.

## Cách tự xuất file `.jar` trên điện thoại (không cần PC)
1. Giải nén toàn bộ thư mục này.
2. Tạo một repository mới trên GitHub và tải toàn bộ các file lên (bao gồm cả thư mục `.github/workflows/build.yml`).
3. Vào tab **Actions** trên GitHub, mở lượt chạy **Build KwokkuShop JAR** mới nhất và tải file **`KwokkuShop-1.0.0.jar`** trong mục **Artifacts**.
4. Chép `KwokkuShop-1.0.0.jar` vào thư mục `plugins/` của server (cần cài sẵn **Vault** và một plugin kinh tế như **EssentialsX**).
