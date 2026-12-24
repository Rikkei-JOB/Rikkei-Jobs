### Tìm ứng viên cho JD seed #1 (TRƯỚC – code DN-03 gốc)

`GET /jobs/a5fa8cbc-ecfb-ceeb-feb5-607d9a4dc190/candidates?page=1&size=20` qua gateway, 10 lần liên tiếp.

| Lần | Thời gian (client) | X-Response-Time | HTTP | Tổng ứng viên | Trên trang | truncated |
|---|---|---|---|---|---|---|
| 1 | 2139 ms | – | 200 | 500 | 20 | true |
| 2 | 2121 ms | – | 200 | 500 | 20 | true |
| 3 | 7454 ms | – | 200 | 500 | 20 | true |
| 4 | 3997 ms | – | 200 | 500 | 20 | true |
| 5 | 1248 ms | – | 200 | 500 | 20 | true |
| 6 | 1319 ms | – | 200 | 500 | 20 | true |
| 7 | 1135 ms | – | 200 | 500 | 20 | true |
| 8 | 927 ms | – | 200 | 500 | 20 | true |
| 9 | 999 ms | – | 200 | 500 | 20 | true |
| 10 | 5449 ms | – | 200 | 500 | 20 | true |

**Trung bình 10 lần: 2679 ms** · lần đầu 2139 ms · trung bình các lần sau 2739 ms · p95 7454 ms · nhỏ nhất 927 ms · lớn nhất 7454 ms

Đạt tiêu chí (< 1 giây trung bình, mọi lần 200): **CHƯA ĐẠT**

Máy đo: Windows_NT 10.0.26200 · CPU AMD Ryzen 5 5500U with Radeon Graphics × 12 luồng · RAM 7.3 GB · Node v22.23.2 · backend chạy bằng Docker Desktop (scripts/dev-up.ps1).
