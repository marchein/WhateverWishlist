import { TestBed } from '@angular/core/testing';
import { NavController } from '@ionic/angular';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { NotifyService } from '../../core/ui';
import { LoginPage } from './login.page';

describe('LoginPage', () => {
  const health = vi.fn();
  let page: LoginPage;

  beforeEach(() => {
    health.mockReset();
    TestBed.configureTestingModule({
      providers: [
        { provide: ApiService, useValue: { health } },
        { provide: AuthService, useValue: {} },
        { provide: NavController, useValue: {} },
        { provide: NotifyService, useValue: {} },
      ],
    });
    page = TestBed.runInInjectionContext(() => new LoginPage());
  });

  it('hides sign-up when the server does not accept new accounts', async () => {
    health.mockResolvedValue({ ok: true, registration: false });
    page.setMode('register');
    await page.ngOnInit();
    expect(page.registrationOpen()).toBe(false);
    expect(page.mode()).toBe('login');
  });

  it('keeps sign-up for older or unreachable servers', async () => {
    health.mockResolvedValueOnce({ ok: true });
    await page.ngOnInit();
    expect(page.registrationOpen()).toBe(true);
    health.mockRejectedValueOnce(new Error('offline'));
    await page.ngOnInit();
    expect(page.registrationOpen()).toBe(true);
  });
});
