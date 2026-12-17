import { nextSteps, type NextStepsInput } from '../lib/nextSteps';

export function NextSteps(props: NextStepsInput) {
  const steps = nextSteps(props);

  return (
    <section className="card" aria-labelledby="next-steps-heading">
      <h2 id="next-steps-heading">What to do next</h2>
      <ul>
        {steps.map((step) => (
          <li key={step}>{step}</li>
        ))}
      </ul>
    </section>
  );
}
