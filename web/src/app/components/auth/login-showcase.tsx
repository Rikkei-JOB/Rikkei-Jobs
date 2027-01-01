"use client"

import Image from "next/image"
import { useEffect, useRef, useState, useSyncExternalStore } from "react"

const AUTOPLAY_MS = 5000
const REDUCED_MOTION_QUERY = "(prefers-reduced-motion: reduce)"

function subscribeReducedMotion(onChange: () => void) {
  const media = window.matchMedia(REDUCED_MOTION_QUERY)
  media.addEventListener("change", onChange)
  return () => media.removeEventListener("change", onChange)
}

function getReducedMotionSnapshot() {
  return window.matchMedia(REDUCED_MOTION_QUERY).matches
}

function getReducedMotionServerSnapshot() {
  return false
}

// Server và lần hydrate đầu trả false, sau hydrate trả true: đánh dấu slide đã gắn sự kiện.
function subscribeNothing() {
  return () => {}
}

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
  const [hovering, setHovering] = useState(false)
  const [focusWithin, setFocusWithin] = useState(false)
  const [stopped, setStopped] = useState(false)
  const reducedMotion = useSyncExternalStore(
    subscribeReducedMotion,
    getReducedMotionSnapshot,
    getReducedMotionServerSnapshot,
  )
  const hydrated = useSyncExternalStore(subscribeNothing, () => true, () => false)
  const touch = useRef<number | null>(null)
  const paused = hovering || focusWithin

  useEffect(() => {
    if (paused || stopped || reducedMotion) return
    const timer = window.setTimeout(() => {
      setIndex((current) => (current + 1) % slides.length)
    }, AUTOPLAY_MS)
    return () => window.clearTimeout(timer)
  }, [index, paused, stopped, reducedMotion])

  function select(n: number) {
    setStopped(true)
    setIndex(((n % slides.length) + slides.length) % slides.length)
  }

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
        data-ready={hydrated ? "true" : undefined}
        className="relative aspect-[3/2] w-full touch-pan-y touch-pinch-zoom overflow-hidden rounded-xl bg-muted lg:aspect-[6/5] lg:min-h-[440px] lg:rounded-2xl"
        onMouseEnter={() => setHovering(true)}
        onMouseLeave={() => setHovering(false)}
        onFocus={() => setFocusWithin(true)}
        onBlur={(event) => {
          const next = event.relatedTarget
          if (!(next instanceof Node) || !event.currentTarget.contains(next)) {
            setFocusWithin(false)
          }
        }}
        onTouchStart={(event) => { touch.current = event.touches.length === 1 ? event.touches[0].clientX : null }}
        onTouchCancel={() => { touch.current = null }}
        onTouchEnd={(event) => {
          if (touch.current === null || event.changedTouches.length === 0) return
          const delta = event.changedTouches[0].clientX - touch.current
          if (Math.abs(delta) > 40) select(index + (delta < 0 ? 1 : -1))
          touch.current = null
        }}
      >
        {slides.map(({ file, alt, position }, i) => (
          <Image
            key={file}
            src={`/brand/${file}.webp`}
            alt={alt}
            fill
            unoptimized
            loading={i === 0 ? "eager" : undefined}
            aria-hidden={index === i ? undefined : true}
            style={{ objectPosition: position }}
            className={`object-cover transition-opacity duration-500 motion-reduce:transition-none ${index === i ? "opacity-100" : "opacity-0"}`}
          />
        ))}
        {/* Viên nền tối giữ chấm đủ tương phản (≥ 3:1) cả trên ảnh sáng. */}
        <div role="group" aria-label="Chọn ảnh" className="absolute bottom-3 left-1/2 flex -translate-x-1/2 rounded-full bg-black/50 px-1">
          {slides.map(({ file }, i) => {
            const active = index === i
            return (
              <button
                key={file}
                type="button"
                aria-label={`Ảnh ${i + 1} trên ${slides.length}`}
                aria-current={active ? "true" : undefined}
                onClick={() => select(i)}
                className="flex h-6 min-w-6 cursor-pointer items-center justify-center rounded-full px-1.5 focus-visible:outline-2 focus-visible:outline-white"
              >
                <span
                  aria-hidden="true"
                  className={`h-2 rounded-full transition-all duration-300 motion-reduce:transition-none ${active ? "w-[22px] bg-white" : "w-2 bg-white/80"}`}
                />
              </button>
            )
          })}
        </div>
      </section>
    </div>
  )
}
