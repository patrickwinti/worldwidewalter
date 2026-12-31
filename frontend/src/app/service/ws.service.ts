import { Injectable, OnDestroy } from '@angular/core';
import { Client, StompSubscription } from '@stomp/stompjs';
import { Observable, Subject } from 'rxjs';
import { AppConfigService } from './app-config.service';

@Injectable({
  providedIn: 'root'
})
export class WsService implements OnDestroy {

  private client: Client | null = null;
  // Desired subscriptions, kept so they can be (re)established on every (re)connect.
  private subscriptions = new Map<string, (body: unknown) => void>();
  // Live STOMP subscriptions of the current connection, so a topic is never subscribed twice.
  private active = new Map<string, StompSubscription>();

  private connected = new Subject<void>();

  constructor(private appConfigService: AppConfigService) {}

  /**
   * Opens the STOMP connection and, on every (re)connect, registers it for the player owning the
   * secret token, so the backend knows the player is present. The public player id is not
   * accepted for this, as anybody in the game can read it.
   */
  connect(gameId: string, playerToken: string): void {
    this.disconnect();
    this.client = new Client({
      brokerURL: this.appConfigService.getWsUrl(),
      reconnectDelay: 5000,
      // Must match WebSocketConfig on the backend: the server pings every 10 s and drops a
      // session it has not heard from for 3 x 5 s, which starts the player's disconnect grace.
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 5000,
      onConnect: () => {
        this.client?.publish({
          destination: '/app/presence/register',
          headers: { gameId, playerToken }
        });
        // Subscriptions of a dropped connection died with it.
        this.active.clear();
        this.subscriptions.forEach((callback, topic) => this.activateSubscription(topic, callback));
        this.connected.next();
      }
    });
    this.client.activate();
  }

  /**
   * Emits each time the connection has been (re)established and all remembered topics have been
   * subscribed again. Messages sent while the socket was down are lost, so whoever relies on a
   * topic should fetch the current state over REST at this point. A connection that is already
   * up is not reported to a late observer.
   */
  getConnectedObservable(): Observable<void> {
    return this.connected.asObservable();
  }

  /**
   * Subscribes to a STOMP topic. The subscription is remembered and re-established
   * automatically after a reconnect. Parsed JSON message bodies are passed to the callback.
   * Subscribing to a topic again replaces the previous callback rather than adding a second one.
   */
  subscribe<T>(topic: string, callback: (body: T) => void): void {
    this.subscriptions.set(topic, callback as (body: unknown) => void);
    this.activateSubscription(topic, callback as (body: unknown) => void);
  }

  /**
   * Stops listening on a STOMP topic, both now and after future reconnects.
   */
  unsubscribe(topic: string): void {
    this.subscriptions.delete(topic);
    this.active.get(topic)?.unsubscribe();
    this.active.delete(topic);
  }

  private activateSubscription(topic: string, callback: (body: unknown) => void): void {
    this.active.get(topic)?.unsubscribe();
    this.active.delete(topic);
    if (this.client?.connected) {
      this.active.set(topic, this.client.subscribe(topic, message => {
        // The connection closes in the background, so messages still arrive after the player has left:
        // the last one of an ended game would take them back to its final screen.
        if (this.subscriptions.get(topic) === callback) {
          callback(JSON.parse(message.body));
        }
      }));
    }
  }

  disconnect(): void {
    this.subscriptions.clear();
    this.active.clear();
    if (this.client?.active) {
      this.client.deactivate();
    }
    this.client = null;
  }

  ngOnDestroy(): void {
    this.disconnect();
  }
}
