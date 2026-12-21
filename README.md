# Chỉ Đường VN (bản v0.1, chưa kiểm thử trên máy thật)

App chỉ đường Android chỉ cho Việt Nam: bản đồ offline, chỉ đường offline, giọng nói tiếng Việt,
cảnh báo camera/biển báo/tốc độ, chọn xe gắn máy / mô tô / ô tô.

- **Android 10 trở lên**: `minSdk 29`, `targetSdk 35`, không đặt `maxSdk` nên cài được trên mọi Android mới hơn.
- **Màn hình**: giao diện dựng bằng mã, dùng dp/sp, tự đổi bố cục khi màn rộng ≥ 600dp (máy tính bảng, xoay ngang),
  xử lý tai thỏ/thanh hệ thống (edge-to-edge của Android 15+).

## Cách có file APK (không cần cài gì trên máy tính)

1. Tạo repo GitHub (công khai để Actions miễn phí), đẩy toàn bộ thư mục này lên nhánh `main`.
2. Vào **Actions → build-data → Run workflow** (làm 1 lần, khoảng 1–3 giờ).
   Workflow tạo 3 tệp và đưa vào Release có tên `data`:
   `vietnam.pmtiles` (bản đồ), `valhalla_tiles.tar` (đường đi), `alerts.json` (cảnh báo).
3. Vào **Actions → build-apk** (tự chạy mỗi lần push). Tải artifact `ChiDuongVN-debug-apk` → giải nén → cài file `.apk`.
   (APK ký bằng khoá debug: đủ để cài thử/dùng cá nhân.)
4. Mở app → cấp quyền vị trí chính xác → bấm **Tải về** (địa chỉ Release đã điền sẵn) → dùng offline.

Muốn tự build trên máy: mở thư mục bằng Android Studio, chạy `bash tools/fetch_glyphs.sh` một lần, rồi Run.

## Cách dùng

Gõ tên ở ô **Tìm điểm đến** (không dấu cũng được, gõ dở vẫn ra, kết quả gần bạn xếp trước) hoặc nhấn giữ trên bản đồ
→ chọn loại xe → **Bắt đầu dẫn đường**.

Dữ liệu tìm kiếm (`places.db`) tạo bằng workflow **build-places** (20–60 phút); lần đầu tìm mà chưa có dữ liệu,
bấm dòng "Chưa có dữ liệu tìm kiếm" để tải. Chưa hỗ trợ tìm theo số nhà.
Cảnh báo (camera, đèn tín hiệu, biển tốc độ…) chạy cả khi chưa dẫn đường.

## Nguồn dữ liệu

| Dữ liệu | Nguồn | Giấy phép |
|---|---|---|
| Đường đi + cảnh báo | OpenStreetMap qua Geofabrik (`asia/vietnam-latest.osm.pbf`) | ODbL |
| Bản đồ nền | Bản dựng Protomaps (PMTiles) cắt theo khung Việt Nam | ODbL (OSM) |
| Chỉ đường offline | Valhalla qua `valhalla-mobile` | MIT |
| Hiển thị | MapLibre Native | BSD-2 |

Bắt buộc ghi nguồn "© OpenStreetMap contributors" (app đã hiển thị trên bản đồ).

## Giới hạn đã biết (đọc kỹ)

- **Chưa build/chạy thử.** Lần build đầu có thể lỗi. Mọi chỗ liên quan thư viện chỉ đường nằm trong
  `ValhallaEngine.kt` (dùng reflection vì chưa kiểm chứng tên lớp). Dán log lỗi của Actions để sửa.
- **Cảnh báo chỉ tốt bằng dữ liệu OSM**: độ phủ camera giám sát, camera đèn đỏ, biển cấm ở Việt Nam chưa kiểm chứng
  và gần như chắc chắn thưa hơn Vietmap (họ có dữ liệu riêng). Mã biển VN trong `tools/build_alerts.py`
  cần đối chiếu QCVN 41:2019. Chưa mã hoá tốc độ mặc định theo luật cho từng loại xe/đường.
- **Phiên bản Valhalla phải khớp**: gói đường đi phải dựng bằng cùng phiên bản Valhalla với thư viện trong app
  (valhalla-mobile 0.6.1 ↔ Valhalla 3.9.2). Sửa `VALHALLA_IMAGE` trong `build-data.yml` nếu app báo lỗi nạp gói.
- **Xe máy/mô tô và cao tốc**: Valhalla chỉ tránh/cấm theo thẻ truy cập trong OSM; app chưa cưỡng chế cấm cao tốc.
- Chưa có: tìm kiếm địa điểm/địa chỉ offline, dẫn đường khi tắt màn hình (cần foreground service),
  tránh trạm thu phí, cấm rẽ theo biển, làn đường.
- **Chủ quyền/nhãn bản đồ**: bản đồ nền lấy từ OSM, cần tự rà soát cách hiển thị Hoàng Sa, Trường Sa và biên giới
  trước khi phát hành rộng rãi. Mặc định app không vẽ đường biên giới.
- Thư viện native của bên thứ ba có thể chưa căn 16 KB; thiết bị dùng trang nhớ 16 KB có thể cần bản thư viện mới hơn.
