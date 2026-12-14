import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { Calculator, Layers, Power, Search, SearchX } from 'lucide-react'
import { PageHeader, EmptyState, Pagination } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import { StatusBadge } from '@/components/ui/Badge'
import Button from '@/components/ui/Button'
import { Drawer } from '@/components/ui/Modal'
import { Input, Select } from '@/components/ui/Field'
import { Category, Product } from '@/types'
import { catalogApi } from '@/lib/mockApi'
import { formatCurrency, formatDateTime } from '@/lib/utils'
import { useUIStore } from '@/store/uiStore'

const PAGE_SIZE = 6

export default function Products() {
  const [params, setParams] = useSearchParams()
  const [products, setProducts] = useState<Product[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [retryKey, setRetryKey] = useState(0)
  const [categories, setCategories] = useState<Category[]>([])
  const [query, setQuery] = useState(params.get('q') ?? '')
  const [categoryId, setCategoryId] = useState('all')
  const [status, setStatus] = useState('all')
  const [page, setPage] = useState(1)
  const [selected, setSelected] = useState<Product | null>(null)
  const [searchEventId, setSearchEventId] = useState<string | null>(null)
  const { pushToast } = useUIStore()

  useEffect(() => {
    catalogApi.listCategories().then(setCategories)
  }, [])

  useEffect(() => {
    setProducts(null)
    setLoadError(null)
    setSearchEventId(null)
    let active = true
    const t = setTimeout(() => {
      catalogApi.searchProducts(query, categoryId, status, (id) => {
        if (active) setSearchEventId(id)
      })
        .then((result) => {
          if (active) setProducts(result)
        })
        .catch((error: unknown) => {
          if (!active) return
          setProducts([])
          setLoadError(error instanceof Error ? error.message : 'Could not load products.')
        })
    }, 250)
    return () => {
      active = false
      clearTimeout(t)
    }
  }, [query, categoryId, status, retryKey])

  useEffect(() => {
    setPage(1)
  }, [query, categoryId, status])

  const categoryMap = useMemo(() => Object.fromEntries(categories.map((c) => [c.id, c.name])), [categories])
  const paged = useMemo(() => (products ?? []).slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE), [products, page])
  const pageCount = Math.max(1, Math.ceil((products?.length ?? 0) / PAGE_SIZE))

  async function toggleStatus(p: Product) {
    const next = p.status === 'active' ? 'inactive' : 'active'
    try {
      await catalogApi.setProductStatus(p.id, next)
      catalogApi.searchProducts(query, categoryId, status).then(setProducts)
      pushToast({
        title: next === 'active' ? 'Product activated' : 'Product deactivated',
        description: next === 'active' ? 'The product is available in the catalog again.' : 'The product is no longer available for new orders.',
        variant: 'success',
      })
      if (selected?.id === p.id) setSelected({ ...p, status: next })
    } catch (error) {
      pushToast({ title: 'Product status was not changed', description: error instanceof Error ? error.message : 'Could not update this product.', variant: 'error' })
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Catalog and pricing"
        title="Products"
        description="Find products by name, SKU or tag. Narrow the list by category and status."
      />

      <Card className="mb-5">
        <div className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center">
          <div className="flex flex-1 items-center gap-2 rounded-md border border-ink-600/12 bg-paper-100/60 px-3 py-2">
            <Search className="h-4 w-4 text-slate-500" />
            <input
              value={query}
              onChange={(e) => {
                setQuery(e.target.value)
                setParams(e.target.value ? { q: e.target.value } : {})
              }}
              placeholder="Search products by name, SKU or tag"
              className="w-full bg-transparent text-sm text-ink-900 placeholder:text-slate-500 focus:outline-none"
            />
          </div>
          <Select value={categoryId} onChange={(e) => setCategoryId(e.target.value)} className="sm:w-52">
            <option value="all">All categories</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>{c.name}</option>
            ))}
          </Select>
          <Select value={status} onChange={(e) => setStatus(e.target.value)} className="sm:w-40">
            <option value="all">All statuses</option>
            <option value="active">Active</option>
            <option value="inactive">Inactive</option>
            <option value="draft">Draft</option>
          </Select>
        </div>
      </Card>

      <Card>
        {loadError ? (
          <div role="alert" className="flex flex-col items-start gap-3 p-5 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="text-sm font-semibold text-ink-900">Products could not be loaded</p>
              <p className="mt-1 text-xs text-slate-600">{loadError}</p>
            </div>
            <Button size="sm" variant="secondary" onClick={() => setRetryKey((key) => key + 1)}>Try again</Button>
          </div>
        ) : products === null ? (
          <TableSkeleton rows={6} cols={6} />
        ) : products.length === 0 ? (
          <EmptyState icon={<SearchX className="h-5 w-5" />} title="No products match this search" description="Try a broader query or clear the category/status filters." />
        ) : (
          <>
            <Table>
              <Thead>
                <tr>
                  <Th>Product</Th>
                  <Th className="hidden md:table-cell">Category</Th>
                  <Th align="right" className="hidden sm:table-cell">Base price</Th>
                  <Th>Status</Th>
                  <Th className="hidden lg:table-cell">Search index</Th>
                  <Th align="right">Actions</Th>
                </tr>
              </Thead>
              <tbody>
                {paged.map((p) => (
                  <Tr key={p.id} onClick={() => {
                    setSelected(p)
                    if (query.trim() && searchEventId) {
                      void catalogApi.recordSearchClick(searchEventId, p.id).catch(error => pushToast({
                        title: 'Search click was not recorded',
                        description: error instanceof Error ? error.message : 'Search analytics is unavailable.',
                        variant: 'error',
                      }))
                    }
                  }}>
                    <Td>
                      <p className="max-w-[150px] truncate font-medium text-ink-900 sm:max-w-none">{p.name}</p>
                      <p className="max-w-[150px] truncate font-mono-num text-xs text-slate-500 sm:max-w-none">{p.sku}</p>
                      <p className="mt-0.5 max-w-[180px] truncate text-xs text-slate-600 sm:hidden">
                        {formatCurrency(p.basePrice, p.currency)} · {categoryMap[p.categoryId] ?? '—'}
                      </p>
                    </Td>
                    <Td className="hidden text-sm text-slate-600 md:table-cell">{categoryMap[p.categoryId] ?? '—'}</Td>
                    <Td align="right" className="hidden font-mono-num sm:table-cell">{formatCurrency(p.basePrice, p.currency)}</Td>
                    <Td><StatusBadge status={p.status} kind="product" /></Td>
                    <Td className="hidden text-xs text-slate-500 lg:table-cell">{p.indexedAt ? `Synced ${formatDateTime(p.indexedAt)}` : 'Not indexed'}</Td>
                    <Td align="right" className="px-1 sm:px-4">
                      <Button
                        size="sm"
                        variant="ghost"
                        className="px-2 sm:px-3"
                        aria-label={p.status === 'active' ? 'Deactivate product' : 'Activate product'}
                        onClick={(e) => { e.stopPropagation(); toggleStatus(p) }}
                      >
                        <Power aria-hidden="true" className="h-4 w-4 sm:hidden" />
                        <span className="hidden sm:inline">{p.status === 'active' ? 'Deactivate' : 'Activate'}</span>
                      </Button>
                    </Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
            <Pagination page={page} pageCount={pageCount} onChange={setPage} total={products.length} pageSize={PAGE_SIZE} />
          </>
        )}
      </Card>

      <ProductDrawer product={selected} onClose={() => setSelected(null)} />
    </div>
  )
}

function ProductDrawer({ product, onClose }: { product: Product | null; onClose: () => void }) {
  const [qty, setQty] = useState(1)
  const [calc, setCalc] = useState<{ unitPrice: number; total: number; tier: string } | null>(null)
  const productId = product?.id

  useEffect(() => {
    if (!productId) return
    setQty(1)
    setCalc(null)
  }, [productId])

  async function calculate() {
    if (!product) return
    const res = await catalogApi.calculatePrice(product.id, qty)
    setCalc(res)
  }

  return (
    <Drawer
      open={!!product}
      onClose={onClose}
      title={product?.name ?? ''}
      subtitle={product && <span className="font-mono-num text-xs text-slate-500">{product.sku}</span>}
    >
      {product && (
        <div className="space-y-6">
          <div className="flex flex-wrap gap-1.5">
            {product.tags.map((t) => (
              <span key={t} className="rounded-full bg-paper-100 px-2 py-1 text-[11px] text-slate-600">{t}</span>
            ))}
          </div>

          <div>
            <p className="mb-2 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">
              <Layers className="h-3.5 w-3.5" /> Pricing tiers
            </p>
            <div className="overflow-hidden rounded-md border border-ink-600/10">
              <table className="w-full text-sm">
                <thead className="bg-paper-100/70 text-xs text-slate-500">
                  <tr><th className="px-3 py-2 text-left">Tier</th><th className="px-3 py-2 text-left">Min qty</th><th className="px-3 py-2 text-right">Unit price</th></tr>
                </thead>
                <tbody>
                  {product.pricingTiers.map((t) => (
                    <tr key={t.id} className="border-t border-ink-600/8">
                      <td className="px-3 py-2 text-ink-800">{t.label}</td>
                      <td className="px-3 py-2 font-mono-num text-ink-700">{t.minQty}+</td>
                      <td className="px-3 py-2 text-right font-mono-num text-ink-900">{formatCurrency(t.unitPrice, product.currency)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="rounded-md border border-ink-600/10 bg-paper-100/50 p-4">
            <p className="mb-3 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">
              <Calculator className="h-3.5 w-3.5" /> Price calculator
            </p>
            <div className="flex items-end gap-2">
              <Input label="Quantity" type="number" min={1} value={qty} onChange={(e) => setQty(Math.max(1, Number(e.target.value)))} className="w-28" />
              <Button variant="secondary" onClick={calculate}>Calculate</Button>
            </div>
            {calc && (
              <div className="mt-3 flex items-center justify-between rounded-md bg-white p-3 text-sm">
                <span className="text-slate-600">Applies <span className="font-medium text-ink-800">{calc.tier}</span> at {formatCurrency(calc.unitPrice, product.currency)}/unit</span>
                <span className="font-mono-num text-base font-semibold text-ledger-600">{formatCurrency(calc.total, product.currency)}</span>
              </div>
            )}
          </div>
        </div>
      )}
    </Drawer>
  )
}
