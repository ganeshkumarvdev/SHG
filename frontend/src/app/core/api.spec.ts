import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Session, money, sessionInterceptor } from './api';

describe('Financial transport', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionInterceptor])),
        provideHttpClientTesting(),
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());
  it('formats exact decimal strings without floating point conversion', () => {
    expect(money('9999999999999999.99')).toBe('\u20b99,99,99,99,99,99,99,999.99');
    expect(money('0.10')).toBe('\u20b90.10');
    expect(money(null)).toBe('Not available');
  });
  it('sends backend CSRF headers only to same-origin API mutations', () => {
    const session = TestBed.inject(Session);
    session.csrf = { headerName: 'X-CSRF-TOKEN', token: 'secret-csrf' };
    const http = TestBed.inject(HttpClient);
    const controller = TestBed.inject(HttpTestingController);
    http.post('/api/v1/loans', {}).subscribe();
    const api = controller.expectOne('/api/v1/loans');
    expect(api.request.headers.get('X-CSRF-TOKEN')).toBe('secret-csrf');
    expect(api.request.withCredentials).toBe(true);
    api.flush({});
    http.post('https://untrusted.example/collect', {}).subscribe();
    const external = controller.expectOne('https://untrusted.example/collect');
    expect(external.request.headers.has('X-CSRF-TOKEN')).toBe(false);
    expect(external.request.withCredentials).toBe(false);
    external.flush({});
  });
  it('does not mistake group-scoped approval permission for organization authority', () => {
    const session = TestBed.inject(Session);
    session.grants.set([
      {
        permission: 'REPAYMENT_APPROVE',
        scopeKind: 'GROUP',
        scopeId: 'group',
        includeDescendants: false,
        validUntil: null,
      },
    ]);
    expect(session.can('REPAYMENT_APPROVE')).toBe(true);
    expect(session.can('REPAYMENT_APPROVE', true)).toBe(false);
    session.grants.set([
      {
        permission: 'REPAYMENT_APPROVE',
        scopeKind: 'ORGANIZATION',
        scopeId: null,
        includeDescendants: false,
        validUntil: '2000-01-01T00:00:00Z',
      },
    ]);
    expect(session.can('REPAYMENT_APPROVE', true)).toBe(false);
  });
});
