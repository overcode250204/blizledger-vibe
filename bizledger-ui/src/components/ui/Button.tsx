import { ButtonHTMLAttributes, forwardRef } from 'react'
import { Loader2 } from 'lucide-react'
import { clsx } from '@/lib/utils'

type Variant = 'primary' | 'secondary' | 'ghost' | 'danger'
type Size = 'sm' | 'md'

interface Props extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant
  size?: Size
  loading?: boolean
  icon?: React.ReactNode
}

const variantClasses: Record<Variant, string> = {
  primary: 'bg-ledger-700 text-white hover:bg-ledger-600 active:bg-ledger-700 disabled:bg-ledger-700',
  secondary: 'bg-white text-ink-800 ring-1 ring-inset ring-ink-600/15 hover:bg-paper-100 active:bg-paper-100',
  ghost: 'bg-transparent text-ink-700 hover:bg-ink-900/5 active:bg-ink-900/10',
  danger: 'bg-crimson-500 text-white hover:bg-crimson-600 active:bg-crimson-600',
}

const sizeClasses: Record<Size, string> = {
  sm: 'min-h-9 px-3 text-xs gap-1.5',
  md: 'h-10 px-4 text-sm gap-2',
}

const Button = forwardRef<HTMLButtonElement, Props>(
  ({ variant = 'secondary', size = 'md', loading, icon, className, children, disabled, ...rest }, ref) => {
    return (
      <button
        ref={ref}
        disabled={disabled || loading}
        className={clsx(
          'inline-flex items-center justify-center rounded-md font-medium transition-colors duration-150',
          'disabled:cursor-not-allowed disabled:opacity-60',
          'focus-visible:outline-2 focus-visible:outline-ledger-500',
          variantClasses[variant],
          sizeClasses[size],
          className
        )}
        {...rest}
      >
        {loading ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden /> : icon}
        {children}
      </button>
    )
  }
)
Button.displayName = 'Button'
export default Button
