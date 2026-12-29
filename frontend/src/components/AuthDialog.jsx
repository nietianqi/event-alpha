import { useEffect, useState } from 'react';
import { useQuery } from '../hooks/useQuery';
import { useSession } from '../hooks/useSession';
import { api } from '../services/api';
import { Dialog, Field, Notice } from './ui';

export default function AuthDialog() {
  const { authMode, openAuth, closeAuth, signIn } = useSession();
  const plans = useQuery('/api/v1/billing/plans');
  const [form, setForm] = useState({ email: '', code: '', password: '' });
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);
  const [cooldown, setCooldown] = useState(0);
  const registering = authMode === 'register';
  const closed = registering && plans.data && !plans.data.registrationOpen;

  useEffect(() => {
    if (cooldown <= 0) return undefined;
    const timer = setTimeout(() => setCooldown(cooldown - 1), 1000);
    return () => clearTimeout(timer);
  }, [cooldown]);

  const set = (name) => (event) => setForm({ ...form, [name]: event.target.value });
  const attempt = async (action) => {
    setBusy(true);
    setMessage(null);
    try {
      await action();
    } catch (error) {
      setMessage({ tone: 'danger', text: error.message });
    } finally {
      setBusy(false);
    }
  };
  const sendCode = () => attempt(async () => {
    const result = await api.sendCode(form.email);
    setCooldown(result.cooldownSec);
    setMessage({ text: result.previewCode ? `${result.message}：${result.previewCode}` : `${result.message}，请查收 ${result.email}` });
  });
  const submit = (event) => {
    event.preventDefault();
    attempt(async () => {
      signIn(registering
        ? await api.register(form.email, form.code, form.password)
        : await api.login(form.email, form.password));
    });
  };

  return (
    <Dialog title={registering ? '注册' : '登录'} onClose={closeAuth}>
      <form className="space-y-4 p-4" onSubmit={submit}>
        {closed && <Notice>验证码邮件服务还没有配置，暂时不能注册新账号。</Notice>}
        <Field label="邮箱">
          <input id="auth-email" className="field" type="email" autoComplete="email" required value={form.email} onChange={set('email')} />
        </Field>
        {registering && (
          <Field label="邮箱验证码">
            <span className="flex gap-2">
              <input id="auth-code" className="field" inputMode="numeric" autoComplete="one-time-code" maxLength={6} required value={form.code} onChange={set('code')} />
              <button type="button" className="btn" disabled={busy || closed || cooldown > 0 || !form.email} onClick={sendCode}>
                {cooldown > 0 ? `${cooldown} 秒后重发` : '发送验证码'}
              </button>
            </span>
          </Field>
        )}
        <Field label="密码" hint={registering ? '8 到 64 位' : undefined}>
          <input
            id="auth-password"
            className="field"
            type="password"
            autoComplete={registering ? 'new-password' : 'current-password'}
            minLength={registering ? 8 : undefined}
            maxLength={64}
            required
            value={form.password}
            onChange={set('password')}
          />
        </Field>
        {message && <Notice tone={message.tone}>{message.text}</Notice>}
        <button type="submit" className="btn btn-primary w-full" disabled={busy || closed}>{registering ? '注册并登录' : '登录'}</button>
        <p className="text-center text-muted">
          {registering ? '已有账号？' : '还没有账号？'}
          <button type="button" className="btn btn-text" onClick={() => { setMessage(null); openAuth(registering ? 'login' : 'register'); }}>
            {registering ? '去登录' : '注册'}
          </button>
        </p>
      </form>
    </Dialog>
  );
}
