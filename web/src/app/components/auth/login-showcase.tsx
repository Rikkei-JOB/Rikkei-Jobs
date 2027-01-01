"use client"

import Image from "next/image"
import { ChevronLeft, ChevronRight, Pause, Play } from "lucide-react"
import { useEffect, useRef, useState } from "react"

// Nguồn dữ liệu duy nhất của slide; sau này có thể thay bằng dữ liệu admin.
// Nguồn ảnh Rikkei Education:
// https://rikkei.edu.vn/rikkei-education-va-datacom-day-manh-ket-noi-tim-kiem-nhan-luc-cong-nghe-tre-tai-viet-nam/
// https://rikkei.edu.vn/rikkei-education-dong-hanh-cung-sinh-vien-hcmute-tai-su-kien-ket-noi-de-thanh-cong-2025/
const slides: { file: string; alt: string; position: string }[] = [
  { file: "datacom-candidates", alt: "Sinh viên trao đổi với đại diện Datacom trong chương trình tuyển dụng của Rikkei Education", position: "50% 50%" },
  { file: "hcmute-careers", alt: "Rikkei Education tại sự kiện Kết nối để thành công 2025 của HCMUTE", position: "68% 50%" },
  { file: "japan-career-talk", alt: "Đại diện Datacom giới thiệu cơ hội việc làm cho kỹ sư Fullstack và AI", position: "50% 50%" },
]

export function LoginShowcase() {
  const [index, setIndex] = useState(0)
  const [playing, setPlaying] = useState(true)
  const touch = useRef<number | null>(null)

  useEffect(() => {
    if (!playing) return
    const timer = window.setTimeout(() => setIndex((index + 1) % slides.length), 3000)
    return () => window.clearTimeout(timer)
  }, [index, playing])

  function move(step: number) {
    setIndex((current) => (current + step + slides.length) % slides.length)
  }

  const control = "grid size-11 cursor-pointer place-items-center rounded-full hover:bg-white/20 focus-visible:outline-2 focus-visible:outline-white"
  return (
    <div className="min-w-0">
      <h2 className="mb-4 text-2xl font-extrabold tracking-tight text-heading sm:text-3xl lg:mb-2">
        Việc làm IT chất lượng, <span className="text-primary">tuyển dụng dựa trên năng lực thật</span>
      </h2>
      <p className="mb-5 text-sm text-muted-foreground sm:text-base max-lg:hidden">
        Kết nối hồ sơ năng lực xác thực từ LMS, thực tập IOC với doanh nghiệp công nghệ đang tuyển dụng.
      </p>
      <section
        aria-label="Ảnh hoạt động Rikkei Jobs"
        className="relative aspect-[3/2] w-full touch-pan-y touch-pinch-zoom overflow-hidden rounded-xl bg-muted lg:aspect-[6/5] lg:min-h-[440px] lg:rounded-2xl"
        onTouchStart={(event) => { touch.current = event.touches.length === 1 ? event.touches[0].clientX : null }}
        onTouchEnd={(event) => {
          if (touch.current === null) return
          const delta = event.changedTouches[0].clientX - touch.current
          if (Math.abs(delta) > 40) move(delta < 0 ? 1 : -1)
          touch.current = null
        }}
      >
        {slides.map(({ file, alt, position }, i) => (
          <Image key={file} src={`/brand/${file}.webp`} alt={alt} fill unoptimized
            aria-hidden={index !== i} style={{ objectPosition: position }}
            className={`object-cover transition-opacity duration-200 motion-reduce:transition-none ${index === i ? "opacity-100" : "opacity-0"}`}
          />
        ))}
        <div className="absolute inset-x-0 bottom-0 flex items-center gap-1 bg-linear-to-t from-black/75 to-transparent px-2 pt-6 pb-1 text-white">
          <button type="button" className={control} aria-label="Ảnh trước" onClick={() => move(-1)}><ChevronLeft size={22} /></button>
          <button type="button" className={control} aria-label="Ảnh tiếp theo" onClick={() => move(1)}><ChevronRight size={22} /></button>
          <span className="ml-auto text-sm tabular-nums">{index + 1} / {slides.length}</span>
          <button type="button" className={control} aria-label={playing ? "Tạm dừng" : "Phát ảnh"} onClick={() => setPlaying(!playing)}>
            {playing ? <Pause size={16} fill="currentColor" /> : <Play size={16} fill="currentColor" />}
          </button>
        </div>
      </section>
    </div>
  )
}
