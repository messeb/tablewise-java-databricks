/**
 * Application layer (second ring of the onion). Use cases orchestrate the domain and talk to the
 * outside world only through the ports in {@code application.port}. No Spring, no SDKs: the
 * infrastructure ring implements the ports and wires the use cases (see {@link net.messeb.tablewise.application.UseCase}).
 */
package net.messeb.tablewise.application;
