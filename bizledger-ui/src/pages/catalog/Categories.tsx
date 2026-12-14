import { useEffect, useState } from 'react'
import { FolderTree, Plus } from 'lucide-react'
import { PageHeader, EmptyState } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import Button from '@/components/ui/Button'
import Badge from '@/components/ui/Badge'
import { Modal } from '@/components/ui/Modal'
import { Input } from '@/components/ui/Field'
import { Category } from '@/types'
import { catalogApi } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'

export default function Categories() {
  const [categories, setCategories] = useState<Category[] | null>(null)
  const [open, setOpen] = useState(false)
  const [name, setName] = useState('')
  const { pushToast } = useUIStore()

  useEffect(() => {
    catalogApi.listCategories().then(setCategories)
  }, [])

  function submit(e: React.FormEvent) {
    e.preventDefault()
    const newCat: Category = {
      id: `cat_${Math.random().toString(36).slice(2, 7)}`,
      name,
      slug: name.toLowerCase().trim().replace(/\s+/g, '-'),
      productCount: 0,
    }
    setCategories((c) => [newCat, ...(c ?? [])])
    setOpen(false)
    setName('')
    pushToast({ title: 'Category created', description: 'The category is available in product filters.', variant: 'success' })
  }

  return (
    <div>
      <PageHeader
        eyebrow="Catalog"
        title="Categories"
        description="High-level product classification partitions."
        action={<Button variant="primary" icon={<Plus className="h-4 w-4" />} onClick={() => setOpen(true)}>New category</Button>}
      />
      <Card>
        {categories === null ? (
          <TableSkeleton rows={4} cols={3} />
        ) : categories.length === 0 ? (
          <EmptyState icon={<FolderTree className="h-5 w-5" />} title="No categories yet" />
        ) : (
          <Table>
            <Thead>
              <tr>
                <Th>Name</Th>
                <Th>Slug</Th>
                <Th align="right">Products</Th>
              </tr>
            </Thead>
            <tbody>
              {categories.map((c) => (
                <Tr key={c.id}>
                  <Td className="font-medium text-ink-900">{c.name}</Td>
                  <Td className="font-mono-num text-xs text-slate-500">{c.slug}</Td>
                  <Td align="right"><Badge tone="neutral">{c.productCount} SKUs</Badge></Td>
                </Tr>
              ))}
            </tbody>
          </Table>
        )}
      </Card>

      <Modal
        open={open}
        onClose={() => setOpen(false)}
        title="Create category"
        footer={
          <>
            <Button variant="ghost" onClick={() => setOpen(false)}>Cancel</Button>
            <Button variant="primary" form="cat-form" type="submit">Create</Button>
          </>
        }
      >
        <form id="cat-form" onSubmit={submit}>
          <Input label="Category name" required value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Networking Equipment" />
        </form>
      </Modal>
    </div>
  )
}
