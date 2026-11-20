import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError } from '../api/client';
import { getSession, redirectToLogin } from '../api/session';
import { createTicket, getCategories } from '../api/tickets';
import { Header } from '../components/Header';
import type { Category, Session } from '../types/api';

type LoadState = 'loading' | 'ready' | 'error' | 'forbidden';

export function CreateTicketPage() {
  const [session, setSession] = useState<Session | null>(null);
  const [categories, setCategories] = useState<Category[]>([]);
  const [state, setState] = useState<LoadState>('loading');
  const [attempt, setAttempt] = useState(0);
  const [submitting, setSubmitting] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState('');
  const [blocked, setBlocked] = useState(false);
  const [signInRequired, setSignInRequired] = useState(false);
  const inFlight = useRef(false);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    async function load() {
      try {
        const actor = await getSession(signal);
        if (signal.aborted) return;
        setSession(actor);
        if (!actor.writerProfile || actor.role !== 'REQUESTER') {
          setState('forbidden');
          return;
        }
        const options = await getCategories(signal);
        if (!signal.aborted) {
          setCategories(options);
          setState('ready');
        }
      } catch (error) {
        if (signal.aborted) return;
        if (error instanceof ApiError && error.status === 401) redirectToLogin();
        else setState('error');
      }
    }
    void load();
    return () => controller.abort();
  }, [attempt]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session?.writerProfile || session.role !== 'REQUESTER' || inFlight.current) return;
    const data = new FormData(event.currentTarget);
    const title = String(data.get('title') ?? '').trim();
    const description = String(data.get('description') ?? '').trim();
    const categoryId = Number(data.get('categoryId'));
    const validation: Record<string, string> = {};
    if (!title || title.length > 200) validation.title = 'Enter a title up to 200 characters.';
    if (!description || description.length > 10000) validation.description = 'Enter a description up to 10,000 characters.';
    if (!Number.isSafeInteger(categoryId) || categoryId <= 0 || !categories.some((category) => category.id === categoryId)) {
      validation.categoryId = 'Select a category.';
    }
    setErrors(validation);
    setFailure('');
    if (Object.keys(validation).length) return;

    inFlight.current = true;
    setSubmitting(true);
    try {
      const ticket = await createTicket({ title, description, categoryId }, session.csrf);
      window.location.assign(`/tickets/${ticket.id}`);
    } catch (error) {
      const status = error instanceof ApiError ? error.status : 0;
      if (error instanceof ApiError && status === 400) {
        const fields = error.fieldErrors;
        setErrors(fields);
        setFailure(Object.keys(fields).length ? 'Check the highlighted fields and try again.' : 'The server could not validate this ticket. Check your information.');
        inFlight.current = false;
      } else {
        setBlocked(true);
        switch (status) {
          case 401:
            setSignInRequired(true);
            setFailure('Your session expired. Sign in again to continue.');
            break;
          case 403:
            setFailure('The request was denied. Check your access before trying again.');
            break;
          case 503:
            setFailure('The service is unavailable. Check the Dashboard before trying again.');
            break;
          default:
            setFailure('The result could not be confirmed. Check the Dashboard before trying again.');
        }
      }
      setSubmitting(false);
    }
  }

  return (
    <>
      <a className="skip-link" href="#main-content">Skip to content</a>
      <Header session={session} isDashboard={false} />
      <main id="main-content" className="container main-content">
        <a className="back-link" href="/">← Back to Dashboard</a>
        <section className="form-panel writer-panel" aria-labelledby="create-heading">
          <h1 id="create-heading">Create ticket</h1>
          {state === 'loading' && <p className="page-intro" role="status">Loading categories…</p>}
          {state === 'forbidden' && <p className="page-intro" role="alert">Ticket creation is unavailable to this account.</p>}
          {state === 'error' && (
            <div className="writer-feedback">
              <p role="alert">Categories could not be loaded.</p>
              <button className="button button-secondary" type="button" onClick={() => {
                setState('loading');
                setAttempt((value) => value + 1);
              }}>Retry categories</button>
            </div>
          )}
          {state === 'ready' && (categories.length === 0 ? (
            <p className="page-intro">No categories are available.</p>
          ) : (
            <form className="ticket-form writer-form" onSubmit={submit} noValidate>
              <div className="field">
                <label htmlFor="title">Title</label>
                <input id="title" name="title" required maxLength={200}
                  aria-invalid={Boolean(errors.title)} aria-describedby={errors.title ? 'title-error' : undefined} />
                {errors.title && <p className="field-error" id="title-error" role="alert">{errors.title}</p>}
              </div>
              <div className="field">
                <label htmlFor="description">Description</label>
                <textarea id="description" name="description" required maxLength={10000}
                  aria-invalid={Boolean(errors.description)} aria-describedby={errors.description ? 'description-error' : undefined} />
                {errors.description && <p className="field-error" id="description-error" role="alert">{errors.description}</p>}
              </div>
              <div className="field">
                <label htmlFor="categoryId">Category</label>
                <select id="categoryId" name="categoryId" required defaultValue=""
                  aria-invalid={Boolean(errors.categoryId)} aria-describedby={errors.categoryId ? 'category-error' : undefined}>
                  <option value="" disabled>Select a category</option>
                  {categories.map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}
                </select>
                {errors.categoryId && <p className="field-error" id="category-error" role="alert">{errors.categoryId}</p>}
              </div>
              {failure && <p className="field-error" role="alert">{failure}</p>}
              {signInRequired && <a href="/login" target="_blank" rel="noopener noreferrer">Sign in in a new tab</a>}
              <div className="form-actions">
                <button className="button button-primary" type="submit" disabled={submitting || blocked}>
                  {submitting ? 'Submitting…' : 'Submit ticket'}
                </button>
              </div>
            </form>
          ))}
        </section>
      </main>
    </>
  );
}
