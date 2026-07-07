# EzCoinFlip

Một plugin lật đồng xu (CoinFlip) mượt mà và đẹp mắt dành cho các máy chủ Minecraft (Spigot, Paper, Folia), hỗ trợ hệ thống GUI tương tác, hiệu ứng âm thanh sống động và hình ảnh hoạt họa hấp dẫn.

---

## ✨ Tính năng nổi bật

* **Giao diện GUI Đẹp mắt & Mượt mà:** Hệ thống giao diện tương tác trực quan cho phép người chơi dễ dàng tạo, tham gia và theo dõi các lượt chơi.
* **Hiệu ứng Hoạt họa (Animation) Sinh động:** Hiệu ứng chuyển động lật đồng xu trực quan ngay trong GUI, tạo cảm giác hồi hộp cho người chơi.
* **Hệ thống Âm thanh đa dạng:** Tích hợp âm thanh khi lật đồng xu, khi thắng hoặc thua (có thể cấu hình đầy đủ).
* **Hỗ trợ Đa nền tảng:** Tương thích tốt với các phiên bản từ 1.20.1 trở lên, hỗ trợ cả máy chủ chạy **Paper** truyền thống và **Folia** (multi-threaded).
* **Tích hợp Nền kinh tế (Economy):** Kết nối liền mạch qua **Vault** làm nhà cung cấp tiền tệ mặc định (hỗ trợ cấu hình PlayerPoints, CoinsEngine).
* **Hỗ trợ Đa ngôn ngữ (Multi-language):** Đi kèm sẵn cấu hình tiếng Anh (`en`) và tiếng Việt (`vi`). Tự động tải ngôn ngữ dựa trên cấu hình trong tệp `config.yml`.
* **Tự động Hoàn tiền (Auto Refund):** Hoàn lại toàn bộ tiền cược cho người chơi khi máy chủ đóng cửa (reload/shutdown) để tránh mất mát dữ liệu tài sản.

---

## 🛠️ Lệnh & Quyền hạn (Commands & Permissions)

### Các lệnh khả dụng

| Lệnh | Mô tả | Bí danh (Alias) |
| :--- | :--- | :--- |
| `/coinflip` | Mở giao diện menu chính của CoinFlip | `/cf` |
| `/coinflip <số_tiền>` | Tạo một lượt cược lật đồng xu mới với số tiền chỉ định | `/cf <số_tiền>` |
| `/coinflip cancel` | Hủy lượt cược đang chờ của bản thân và nhận lại tiền | `/cf cancel` |
| `/coinflip toggle` | Bật/tắt thông báo từ trò chơi | `/cf toggle` |
| `/coinflip reload` | Tải lại toàn bộ cấu hình hệ thống | `/cf reload` |

### Các quyền hạn cài đặt

* `ezcoinflip.use` (Mặc định: tất cả người chơi) - Cho phép sử dụng lệnh `/coinflip` để chơi game.
* `ezcoinflip.reload` (Mặc định: OP) - Cho phép thực hiện lệnh nạp lại cấu hình `/coinflip reload`.

---

## ⚙️ Cấu hình hệ thống (Configuration)

Thư mục cấu hình plugin bao gồm:
* `config.yml`: Cấu hình chính (chọn loại tiền tệ, cài đặt giới hạn cược, thời gian đếm ngược, ngôn ngữ hiển thị).
* `sounds.yml`: Định nghĩa các âm thanh phát ra tương ứng với từng trạng thái (click, lật xu, thắng, thua).
* `animation.yml`: Tùy biến các khung hình và hiệu ứng hoạt họa khi lật xu.
* `languages/`: Thư mục lưu trữ các tệp ngôn ngữ của plugin (ví dụ: `en.yml`, `vi.yml`, `en_main.yml`, `vi_main.yml`).

---

## 🚀 Hướng dẫn Biên dịch & Cài đặt (Build & Installation)

### Yêu cầu hệ thống
* **Java Development Kit (JDK) 17** hoặc mới hơn.
* **Apache Maven** được cài đặt trên máy.

### Cách biên dịch từ mã nguồn
Mở thư mục dự án và chạy lệnh Maven sau:
```bash
mvn clean package
```

Sau khi quá trình build hoàn tất, tệp jar thành phẩm sẽ nằm trong thư mục `target/`:
* `target/EzCoinFlip.jar` (Sử dụng tệp này để cài đặt vào thư mục `plugins/` của máy chủ).

---

## 📝 Bản quyền & Tác giả
* **Tác giả:** RarinNE - ezstudio
* **Phiên bản hiện tại:** 1.0
# EzCoinflip
