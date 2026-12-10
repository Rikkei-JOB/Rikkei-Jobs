"use client"

import * as React from "react"
import { cn } from "cn"

export interface SliderProps extends React.AriaAttributes {
  value: number | null
  onValueChange: (value: number) => void
  min?: number
  max?: number
  step?: number
  id?: string
  disabled?: boolean
  className?: string
}

/** Thanh trượt chọn điểm theo thang số; khi chưa có giá trị hiển thị thumb ở mốc nhỏ nhất. */
function Slider({
  value,
  onValueChange,
  min = 0,
  max = 100,
  step = 1,
  id,
  disabled,
  className,
  ...ariaProps
}: SliderProps) {
  const isUnset = value === null
  const displayValue = isUnset ? min : value

  return (
    <input
      type="range"
      data-slot="slider"
      id={id}
      min={min}
      max={max}
      step={step}
      value={displayValue}
      disabled={disabled}
      onChange={(event) => onValueChange(Number(event.target.value))}
      {...ariaProps}
      aria-valuetext={isUnset ? "Chưa chấm" : String(value)}
      className={cn(
        "h-2 w-full cursor-pointer appearance-none rounded-full accent-[var(--brand)] transition-colors outline-none",
        "focus-visible:ring-2 focus-visible:ring-[var(--brand)] focus-visible:ring-offset-2",
        "disabled:pointer-events-none disabled:cursor-not-allowed disabled:opacity-50",
        "aria-invalid:ring-2 aria-invalid:ring-destructive/30",
        "[&::-webkit-slider-thumb]:size-5 [&::-webkit-slider-thumb]:appearance-none [&::-webkit-slider-thumb]:rounded-full [&::-webkit-slider-thumb]:border-2 [&::-webkit-slider-thumb]:border-white [&::-webkit-slider-thumb]:bg-[var(--brand)] [&::-webkit-slider-thumb]:shadow-sm [&::-webkit-slider-thumb]:transition-colors [&::-webkit-slider-thumb]:hover:bg-[var(--brand-hover)]",
        "[&::-moz-range-track]:h-2 [&::-moz-range-track]:rounded-full",
        "[&::-moz-range-thumb]:size-5 [&::-moz-range-thumb]:rounded-full [&::-moz-range-thumb]:border-2 [&::-moz-range-thumb]:border-white [&::-moz-range-thumb]:bg-[var(--brand)] [&::-moz-range-thumb]:shadow-sm [&::-moz-range-thumb]:transition-colors [&::-moz-range-thumb]:hover:bg-[var(--brand-hover)]",
        isUnset
          ? "bg-muted/50 opacity-70 [&::-moz-range-track]:bg-muted/50"
          : "bg-muted [&::-moz-range-track]:bg-muted",
        className
      )}
    />
  )
}

export { Slider }
