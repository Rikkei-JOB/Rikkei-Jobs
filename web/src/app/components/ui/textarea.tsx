import * as React from "react"
import { cn } from "cn"

/** Ô nhập văn bản nhiều dòng theo cùng token viền và focus với Input. */
function Textarea({ className, ...props }: React.ComponentProps<"textarea">) {
  return (
    <textarea
      data-slot="textarea"
      className={cn(
        "min-h-20 w-full min-w-0 resize-y rounded-lg border border-input bg-white px-3.5 py-2 text-base text-foreground shadow-2xs transition-colors outline-none placeholder:text-muted-foreground hover:border-[#94A3B8] focus-visible:border-ring focus-visible:ring-2 focus-visible:ring-ring/20 disabled:pointer-events-none disabled:cursor-not-allowed disabled:bg-muted/60 disabled:opacity-60 aria-invalid:border-destructive aria-invalid:ring-2 aria-invalid:ring-destructive/20 md:text-sm",
        className
      )}
      {...props}
    />
  )
}

export { Textarea }
