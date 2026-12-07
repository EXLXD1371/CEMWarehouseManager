import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, refreshCsrf, send } from './api'
import { timeText } from './types'

afterEach(() => vi.unstubAllGlobals())
describe('API contract', () => {
  it('uses relative same-origin API and obtains CSRF before writes', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' })),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ id: '01010101' })))
    vi.stubGlobal('fetch', fetch)
    await refreshCsrf()
    const value = await send<{ id: string }>('/equipment', { id: '01010101' })
    expect(value.id).toBe('01010101')
    const [url, options] = fetch.mock.calls[1]!
    expect(url).toBe('/api/equipment')
    expect(options.credentials).toBe('same-origin')
    expect(options.headers.get('X-CSRF-TOKEN')).toBe('csrf-test')
    expect(JSON.parse(options.body).id).toBe('01010101')
  })
  it('surfaces server conflict instead of reporting a successful return', async () => {
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockResolvedValue(
          new Response(JSON.stringify({ message: '设备已经归还' }), { status: 409 }),
        ),
    )
    await expect(api('/loans/1')).rejects.toMatchObject({ status: 409, message: '设备已经归还' })
  })
  it('shows missing historical dates as empty', () => {
    expect(timeText(null)).toBe('')
    expect(timeText('2026-12-07T12:30:01')).toBe('2026-12-07 12:30:01')
  })
})
